package dev.zenmobile.browser.sync

import android.content.Context
import dev.zenmobile.browser.tr
import dev.zenmobile.sync.SyncCredentials
import dev.zenmobile.sync.SyncError
import dev.zenmobile.sync.ZenAccount
import mozilla.appservices.fxaclient.DeviceConfig
import mozilla.appservices.fxaclient.FxaClient
import mozilla.appservices.fxaclient.FxaConfig
import mozilla.appservices.fxaclient.FxaEvent
import mozilla.appservices.fxaclient.FxaException
import mozilla.appservices.fxaclient.FxaServer
import mozilla.appservices.fxaclient.FxaState
import mozilla.appservices.fxaclient.InternalException
import mozilla.appservices.init_rust_components.initialize
import mozilla.appservices.sync15.DeviceType
import mozilla.appservices.viaduct.initBackend
import java.io.File
import java.io.IOException
import java.net.URI
import java.net.URLDecoder

/**
 * The user's Mozilla account on this phone. Everything but [signedIn] and [isAnswer]
 * may use the network: one call at a time, never on the main thread. They throw IOException without
 * a network and SyncError.Auth when the account has to be signed in to again, or
 * SyncError.KeyNotGiven when that has to be done with its password.
 */
class MozillaAccount(context: Context) : ZenAccount {
    /** Written only when signing in succeeds: the tokens and Sync keys that last. */
    private val file = SecretFile(File(context.noBackupFilesDir, NAME), KeystoreKey(NAME))

    /** The account in [file], once it was needed. */
    @Volatile
    private var account: FxaClient? = null

    /** The sign-in whose page is open. Only in memory: if the app is closed meanwhile, it has to begin again. */
    private var attempt: FxaClient? = null

    /** An account is remembered here. Quick: for the main thread too. */
    val signedIn: Boolean get() = file.exists

    /** The address of the page where the user signs in. Forgets the previous attempt. */
    fun beginSignIn(): String {
        forgetAttempt()
        val state =
            asking {
                val client = FxaClient(FxaConfig(FxaServer.Release, CLIENT_ID, ANSWER_ADDRESS))
                attempt = client
                client.processEvent(FxaEvent.Initialize(DeviceConfig(DEVICE_NAME, DeviceType.MOBILE, emptyList())))
                client.processEvent(FxaEvent.BeginOAuthFlow("sync", listOf("profile", SYNC_SCOPE), "home-menu"))
            }
        return (state as? FxaState.Authenticating)?.oauthUrl ?: throw network.trouble ?: SyncError.Protocol("no sign-in page")
    }

    /** Whether the address is where the sign-in page goes when the user is done. Quick. */
    fun isAnswer(url: String): Boolean = signInAnswer(url) != null

    /** Remembers the account whose sign-in page went to [answer]. */
    fun finishSignIn(answer: String) {
        val client = attempt ?: throw SyncError.Auth("no sign-in was open")
        attempt = null
        val (code, state) = signInAnswer(answer)?.codeAndState() ?: throw SyncError.Auth("the sign-in page gave no code")
        if (asking { client.processEvent(FxaEvent.CompleteOAuthFlow(code, state)) } != FxaState.Connected) {
            client.close()
            throw network.trouble ?: SyncError.Auth("signing in was refused: ${network.refusal}")
        }
        val previous = runCatching { saved() }.getOrNull()
        try {
            checkKey(client, replaces = previous != null)
            file.write(asking { client.toJSONString() }.toByteArray())
        } catch (e: Exception) {
            leave(client)
            throw e
        }
        account = client
        previous?.let(::leave)
    }

    /**
     * An account without its key can't be read, so it isn't worth remembering. Other trouble may pass;
     * still, the account that is already here isn't given up for one that may not work.
     */
    private fun checkKey(
        client: FxaClient,
        replaces: Boolean,
    ) {
        try {
            if (asking { client.getAccessToken(SYNC_SCOPE) }.key == null) throw SyncError.KeyNotGiven()
        } catch (e: Exception) {
            if (replaces || e is SyncError.KeyNotGiven) throw e
        }
    }

    override suspend fun credentials(): SyncCredentials? {
        val client = saved() ?: return null
        return asking {
            val token =
                try {
                    client.getAccessToken(SYNC_SCOPE)
                } catch (e: FxaException.Other) {
                    // To a sign-in that was ended elsewhere the server says only "bad request".
                    if (network.trouble == null && !client.checkAuthorizationStatus().active) throw SyncError.Auth("signed out elsewhere")
                    throw e
                }
            val key = token.key ?: throw SyncError.KeyNotGiven()
            SyncCredentials(client.getTokenServerEndpointURL(), token.token, key.kid, key.k)
        }
    }

    /** Who is signed in, as the account server tells. */
    fun profile(): AccountProfile? =
        saved()?.let { client -> asking { client.getProfile(false) } }?.let { AccountProfile(it.displayName?.ifBlank { null }, it.email) }

    /** This phone among the account's devices; null when it isn't there. */
    fun deviceId(): String? = saved()?.let { client -> asking { client.getCurrentDeviceId() } }?.ifEmpty { null }

    /** The server refused what [credentials] gave: next time ask for a new token. */
    fun forgetToken() {
        account?.clearAccessTokenCache()
    }

    /** Forgets the account; works without a network too: then only the server keeps this phone in its list. */
    fun signOut() {
        forgetAttempt()
        val client = runCatching { saved() }.getOrNull()
        account = null
        file.delete()
        client?.let(::leave)
    }

    /**
     * The remembered account. It isn't sent the Initialize event: that asks the server, and without a
     * network the library would take the account for signed out. Tokens are given without it too.
     */
    private fun saved(): FxaClient? {
        account?.let { return it }
        val state = file.read() ?: return null
        return asking {
            try {
                FxaClient.fromJSONString(state.decodeToString()).also { account = it }
            } catch (_: FxaException) {
                file.delete()
                null
            }
        }
    }

    private fun forgetAttempt() {
        attempt?.close()
        attempt = null
    }

    /** Takes this phone off the account's list of devices, if the server can be reached. */
    private fun leave(client: FxaClient) {
        runCatching { client.disconnect() }
        client.close()
    }

    /** Runs [ask] with the library ready, its errors turned to ours: their texts could hold what isn't for the log. */
    private fun <T> asking(ask: () -> T): T =
        try {
            network.trouble = null
            network.refusal = null
            ask()
        } catch (e: FxaException) {
            throw when (e) {
                is FxaException.Network -> IOException("the account server wasn't reached")
                is FxaException.SyncScopedKeyMissingInServerResponse -> SyncError.KeyNotGiven()
                is FxaException.Authentication -> SyncError.Auth("the account server refused: ${e::class.simpleName}, ${network.refusal}")
                else -> network.trouble ?: SyncError.Protocol("account: ${e::class.simpleName}")
            }
        } catch (_: InternalException) {
            throw SyncError.Protocol("the account library failed")
        }

    companion object {
        /** What the account's lists of devices call this phone. */
        val DEVICE_NAME: String
            get() = tr("Stillwater on Android", "Stillwater telefone")

        private const val NAME = "mozilla-account"

        private const val SYNC_SCOPE = "https://identity.mozilla.com/apps/oldsync"
    }
}

/** What the user calls themselves in their account; only for showing it to them. */
class AccountProfile(
    val name: String?,
    val email: String,
)

/** The library, made ready when first used; one for the whole process. */
private val network: AccountNetwork by lazy {
    initialize()
    AccountNetwork().also(::initBackend)
}

/**
 * Mozilla's own example browser: https://github.com/mozilla-mobile/reference-browser. Mozilla gives ids
 * of their own only to those it chooses, and may stop taking this one: then nobody can sign in until
 * it is changed here.
 */
private const val CLIENT_ID = "3c49430b43dfba77"
private const val ANSWER_ADDRESS = "https://accounts.firefox.com/oauth/success/$CLIENT_ID"

/** [url] if it is exactly [ANSWER_ADDRESS], whatever its query; else null. */
internal fun signInAnswer(url: String): URI? {
    val expected = URI(ANSWER_ADDRESS)
    val uri = runCatching { URI(url) }.getOrNull() ?: return null
    return uri.takeIf { it.scheme == expected.scheme && it.rawAuthority == expected.rawAuthority && it.rawPath == expected.rawPath }
}

/** What the sign-in page answered; null unless there is exactly one of each. */
internal fun URI.codeAndState(): Pair<String, String>? {
    val fields = rawQuery.orEmpty().split('&').map { it.substringBefore('=') to it.substringAfter('=', "") }

    fun only(name: String): String? =
        fields
            .singleOrNull { it.first == name }
            ?.let { URLDecoder.decode(it.second, "UTF-8") }
            ?.takeIf { it.isNotEmpty() }
    return (only("code") ?: return null) to (only("state") ?: return null)
}
