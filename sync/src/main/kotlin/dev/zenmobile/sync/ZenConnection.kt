/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package dev.zenmobile.sync

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.security.SecureRandom
import java.util.Base64

/**
 * What the signed-in Mozilla account provides for Sync: the token server, an OAuth access token,
 * and the `oldsync` scoped key (its id is the token server's `X-KeyID`; [scopedKey] is `k`).
 * Not a data class, so the secrets can't reach a log through `toString`.
 */
class SyncCredentials(
    val tokenServerUrl: String,
    val accessToken: String,
    val keyId: String,
    val scopedKey: String,
)

/** The Mozilla account Sync uses. Null credentials mean "not signed in". */
fun interface ZenAccount {
    suspend fun credentials(): SyncCredentials?
}

/** The decrypted `spaces` collection. */
data class ZenSnapshot(
    val records: List<ZenRecord>,
    /** Every live record as it is stored, by id, including the kinds and fields this app ignores. */
    val cleartexts: Map<String, JSONObject>,
    /** Ids of records deleted on the server (encrypted tombstones). */
    val tombstones: Set<String>,
    /** Records that couldn't be decrypted or understood (kept on the server; never overwritten). */
    val unreadable: Set<String>,
    /** Server timestamp per record id. */
    val modified: Map<String, Double>,
    val lastModified: Double?,
) {
    val layout: ZenLayout? get() = records.filterIsInstance<ZenLayout>().firstOrNull()

    /** This one, with what was read or written [later]. */
    internal operator fun plus(later: ZenSnapshot): ZenSnapshot {
        val changed = later.modified.keys
        return ZenSnapshot(
            records = records.filter { it.id !in changed } + later.records,
            cleartexts = cleartexts - changed + later.cleartexts,
            tombstones = tombstones - changed + later.tombstones,
            unreadable = unreadable - changed + later.unreadable,
            modified = modified + later.modified,
            lastModified = later.lastModified,
        )
    }

    /** The `X-If-Unmodified-Since` for writing [id] on the strength of this snapshot. */
    fun conditionFor(id: String): Double = modified[id] ?: SyncStorage.CREATE_ONLY

    fun summary(): ZenSummary {
        val tabs = records.filterIsInstance<ZenTab>()
        return ZenSummary(
            spaces = records.count { it is ZenSpace },
            normalTabs = tabs.count { it.isNormalTab && !it.isEssential },
            pinnedTabs = tabs.count { !it.isNormalTab && !it.isEssential },
            essentials = tabs.count { it.isEssential },
            folders = records.count { it is ZenFolder },
            unreadable = unreadable.size,
        )
    }
}

data class ZenSummary(
    val spaces: Int,
    val normalTabs: Int,
    val pinnedTabs: Int,
    val essentials: Int,
    val folders: Int,
    val unreadable: Int = 0,
)

/** A connection to the account's Sync storage, with the `spaces` collection's key. */
class ZenConnection(
    val storage: SyncStorage,
    val keys: KeyBundle,
    /** What [changes] said just before [keys] were read. */
    val opened: Map<String, Double>,
    /** The key of another collection. */
    private val keysOf: (String) -> KeyBundle = { keys },
) {
    /**
     * Whether desktop syncs ordinary tabs, from its synced prefs; null when they are missing, don't
     * say or can't be read. An empty tab list is not such a signal. Other apps' prefs (Thunderbird
     * has its own record) don't count either way.
     */
    fun normalTabsEnabled(): Boolean? {
        val record = storage.read(PREFS, DESKTOP_PREFS_ID) ?: return null
        val values = cleartextOf(record, keysOf(PREFS))?.optJSONObject("value") ?: return null
        return ZenWire.flag(values.opt(NORMAL_TABS_PREF))
    }

    /**
     * When each collection last changed, by its name. Nothing new to read while that of a collection
     * stays the same: every question below would be answered as before.
     */
    fun changes(): Map<String, Double> = storage.modified()

    /** How many devices the account's Sync knows of; null when the server doesn't say. */
    fun devices(): Int? =
        try {
            storage.counts()[CLIENTS] ?: 0
        } catch (_: SyncError.Http) {
            null
        }

    /**
     * The whole `spaces` collection, decrypted. Only what was written since [known] is asked for, if
     * that is given; the collection must not have been emptied meanwhile (`meta` tells). Blocking.
     */
    fun readSnapshot(known: ZenSnapshot? = null): ZenSnapshot {
        val since = known?.lastModified ?: return read(storage.readAll(SPACES_COLLECTION))
        val news = storage.readAll(SPACES_COLLECTION, newer = since)
        // Older than before: it isn't the same collection any more.
        if ((news.lastModified ?: 0.0) < since) return readSnapshot()
        return known + read(news)
    }

    private fun read(read: CollectionRead): ZenSnapshot {
        val records = mutableListOf<ZenRecord>()
        val cleartexts = linkedMapOf<String, JSONObject>()
        val tombstones = mutableSetOf<String>()
        val unreadable = mutableSetOf<String>()
        read.records.forEach { stored ->
            val cleartext = cleartextOf(stored, keys)
            when {
                cleartext == null -> unreadable += stored.id
                ZenWire.isTombstone(cleartext) -> tombstones += stored.id
                else -> {
                    val record = ZenWire.decode(cleartext)
                    if (record != null) records += record
                    if (record != null || isContainer(cleartext)) cleartexts[stored.id] = cleartext else unreadable += stored.id
                }
            }
        }
        return ZenSnapshot(records, cleartexts, tombstones, unreadable, read.records.associate { it.id to it.modified }, read.lastModified)
    }

    /**
     * The version of Zen's `spaces` engine as declared in `meta/global` (cleartext), or null when
     * it isn't declared.
     */
    fun engineVersion(): Int? = engine(SPACES_COLLECTION)?.let(::versionOf)

    /** What `meta/global` says about a collection: the version of its format, and which upload of it this is. */
    private fun engine(collection: String): JSONObject? {
        val meta = storage.read(META, "global") ?: return null
        return runCatching { JSONObject(meta.payload) }.getOrNull()?.optJSONObject("engines")?.optJSONObject(collection)
    }

    private fun versionOf(engine: JSONObject): Int? = (engine.opt("version") as? Number)?.takeIf { it.toDouble() == it.toInt().toDouble() }?.toInt()

    /**
     * What the account holds of one [kind]. Only what was written since [known] is asked for, if that
     * is still the same collection. Blocking.
     */
    internal fun <T : Any> readSaved(
        kind: SavedKind<T>,
        known: Saved<T>?,
    ): SavedAnswer<T> {
        val engine = engine(kind.collection) ?: return SavedAnswer.Off
        if (versionOf(engine).let { it == null || it > kind.version }) return SavedAnswer.Newer
        val syncId = ZenWire.string(engine, "syncID")
        val since = known?.lastModified?.takeIf { known.syncId == syncId }
        val news = storage.readAll(kind.collection, since, kind.newest?.count)
        // Older than before: it isn't the same collection any more.
        val same = since != null && (news.lastModified ?: 0.0) >= since
        val read = if (same || since == null) news else storage.readAll(kind.collection, newest = kind.newest?.count)
        val items = known?.takeIf { same }?.items.orEmpty().toMutableMap()
        val unreadable = known?.takeIf { same }?.unreadable.orEmpty().toMutableSet()
        val key = keysOf(kind.collection)
        read.records.forEach { stored ->
            val record = cleartextOf(stored, key)
            items -= stored.id
            unreadable -= stored.id
            if (record == null) unreadable += stored.id else if (!ZenWire.isTombstone(record)) kind.decode(record)?.let { items[stored.id] = it }
        }
        return SavedAnswer.News(Saved(kind.newestOf(items), unreadable, read.lastModified, syncId))
    }

    /** Writes one record of `spaces`, unless the server has a newer one than [ifUnmodifiedSince]. */
    internal fun write(
        id: String,
        cleartext: JSONObject,
        ifUnmodifiedSince: Double,
    ): PutResult = storage.write(SPACES_COLLECTION, id, encrypted(cleartext, keys), ifUnmodifiedSince)

    /**
     * Puts this phone on the account's list of Sync devices, or keeps it there: a record is forgotten
     * when it isn't renewed. Zen sends its changes at once only when it knows of another device.
     */
    fun introduce(
        device: SyncDevice,
        now: Long = System.currentTimeMillis(),
    ) {
        val key = keysOf(CLIENTS)
        val stored = storage.read(CLIENTS, device.id)
        val there = stored?.let { cleartextOf(it, key) }
        val fields = device.fields()
        val told = there != null && fields.all { (name, value) -> there.opt(name).toString() == value.toString() }
        if (told && now / 1000.0 - stored.modified < RENEW_S) return
        val record = there ?: JSONObject().put("id", device.id)
        fields.forEach { (name, value) -> record.put(name, value) }
        // Should somebody else have just written it, there is always a next time.
        storage.write(CLIENTS, device.id, encrypted(record, key), stored?.modified ?: SyncStorage.CREATE_ONLY, ttl = FORGET_S)
    }

    private fun encrypted(
        cleartext: JSONObject,
        key: KeyBundle,
    ): String = RecordCrypto.encrypt(cleartext.toString().toByteArray(Charsets.UTF_8), key)

    /** What [record] holds, or null if it can't be read or names another id than it's stored under. */
    private fun cleartextOf(
        record: StoredRecord,
        key: KeyBundle,
    ): JSONObject? =
        runCatching { JSONObject(String(RecordCrypto.decrypt(record.payload, key), Charsets.UTF_8)) }
            .getOrNull()
            ?.takeIf { it.opt("id") == record.id }

    /** Containers aren't modelled, but they are a known kind; anything else undecodable is unreadable. */
    private fun isContainer(cleartext: JSONObject) = cleartext.opt("kind") == "container" && cleartext.opt("data") is JSONObject

    companion object {
        /** The `spaces` engine version this app writes (Zen's `ZenSpacesSyncEngine`). */
        const val SUPPORTED_ENGINE_VERSION = 3

        internal const val CRYPTO = "crypto"
        internal const val CLIENTS = "clients"
        internal const val PREFS = "prefs"
        internal const val META = "meta"

        /** What a [ZenView] is made of. */
        internal val READ = setOf(SPACES_COLLECTION, PREFS, META, CRYPTO, CLIENTS)

        /** Firefox renews its own record of a device every week, and has it forgotten after three. */
        private const val RENEW_S = 7 * 86_400
        private const val FORGET_S = 21 * 86_400

        /** Whether the keys changed between two answers of [changes]: then the connection must be opened again. */
        internal fun rekeyed(
            before: Map<String, Double>?,
            now: Map<String, Double>,
        ): Boolean = before?.get(CRYPTO) != now[CRYPTO]

        private const val NORMAL_TABS_PREF = "zen.spaces-sync.normal-tabs"

        /**
         * The `prefs` record desktop writes: Firefox keeps one per application, named after its id
         * (`PREFS_GUID` in `prefs.sys.mjs`). Zen has kept Firefox's own id, so if desktop Firefox
         * uses the same account and wrote last, the pref is missing here and that means "no".
         */
        internal val DESKTOP_PREFS_ID: String =
            Base64.getUrlEncoder().encodeToString("{ec8030f7-c20a-464f-9b0e-13a3a9e97384}".toByteArray())

        private const val TOKEN_PATH = "/1.0/sync/1.5"

        /**
         * Exchanges the account's token for storage credentials, then reads `crypto/keys` with the
         * scoped key. Never creates `crypto/keys`.
         */
        fun open(
            credentials: SyncCredentials,
            transport: SyncHttpTransport = UrlConnectionTransport(),
        ): ZenConnection {
            val request =
                SyncHttpRequest(
                    "GET",
                    httpsUrl(tokenEndpoint(credentials.tokenServerUrl)),
                    mapOf("Authorization" to "Bearer ${credentials.accessToken}", "X-KeyID" to credentials.keyId, "Accept" to "application/json"),
                    null,
                )
            val response = transport.execute(request)
            if (response.status == 401 || response.status == 403) throw SyncError.Auth("token server refused: ${response.status} ${refusal(response.body)}")
            if (response.status !in 200..299) throw SyncError.Http(response.status)
            val storage =
                parsing("token server response") {
                    val token = JSONObject(String(response.body, Charsets.UTF_8))
                    val hawkKey = requiredString(token, "key").toByteArray(Charsets.UTF_8)
                    HttpSyncStorage(requiredString(token, "api_endpoint"), requiredString(token, "id"), hawkKey, transport)
                }
            val syncKey = KeyBundle.fromScopedKey(credentials.scopedKey)
            // Before the keys: should they change in between, that is noticed the next time.
            val opened = storage.modified()
            return ZenConnection(storage, collectionKeys(storage, syncKey), opened) { collectionKeys(storage, syncKey, it) }
        }

        /** The token server's own word for why, such as `invalid-credentials`; nothing else it may have sent. */
        internal fun refusal(body: ByteArray): String? =
            runCatching { JSONObject(String(body, Charsets.UTF_8)).optString("status") }
                .getOrNull()
                ?.takeIf { it.matches(Regex("[a-z-]{1,40}")) }

        /** The account may give the token server's base URL or its full Sync 1.5 endpoint. */
        internal fun tokenEndpoint(base: String): String {
            val trimmed = base.trimEnd('/')
            return if (trimmed.endsWith(TOKEN_PATH)) trimmed else trimmed + TOKEN_PATH
        }

        /** The [collection] key from `crypto/keys`, falling back to the default key. */
        internal fun collectionKeys(
            storage: SyncStorage,
            syncKey: KeyBundle,
            collection: String = SPACES_COLLECTION,
        ): KeyBundle {
            val stored = storage.read("crypto", "keys") ?: throw SyncError.KeysMissing()
            return parsing("crypto/keys") {
                val keys = JSONObject(String(RecordCrypto.decrypt(stored.payload, syncKey), Charsets.UTF_8))
                val pair = keys.optJSONObject("collections")?.optJSONArray(collection) ?: keys.optJSONArray("default") ?: throw SyncError.KeysMissing()

                fun part(index: Int) = pair.opt(index) as? String ?: throw SyncError.Crypto("bso base64")
                KeyBundle.fromBase64Pair(part(0), part(1))
            }
        }
    }
}

/** This phone, as the account's Sync lists it: a record of `clients`, with Firefox's fields. */
data class SyncDevice(
    /** Made once, by [newId]. */
    val id: String,
    val name: String,
    /** Its id among the devices of the Mozilla account. Without one there Firefox doesn't count it. */
    val accountId: String,
    val version: String,
    val appPackage: String,
) {
    internal fun fields(): Map<String, Any> =
        mapOf(
            "name" to name,
            "type" to "mobile",
            "version" to version,
            "protocols" to JSONArray(listOf("1.5")),
            "os" to "Android",
            "appPackage" to appPackage,
            "application" to name,
            "fxaDeviceId" to accountId,
        )

    companion object {
        /** Like Firefox's: twelve characters that need no escaping. */
        fun newId(): String = Base64.getUrlEncoder().encodeToString(ByteArray(9).also(SecureRandom()::nextBytes))
    }
}

/** What the app shows about the connection. */
sealed interface ZenSyncStatus {
    data object SignedOut : ZenSyncStatus

    data class Connected(val summary: ZenSummary) : ZenSyncStatus

    /** Signed in, but the collection is empty (Zen's Spaces sync is off, or never ran). */
    data object NothingFromDesktop : ZenSyncStatus

    /** [detail] is for logs; it never contains credentials. */
    data class Failed(
        val reason: Reason,
        val detail: String = "",
    ) : ZenSyncStatus

    enum class Reason { KeysMissing, Network, SignIn, Other }
}

/** Reads (never writes) what the account holds. Blocking network: call off the main thread. */
object ZenSyncCheck {
    suspend fun run(
        account: ZenAccount,
        transport: SyncHttpTransport = UrlConnectionTransport(),
    ): ZenSyncStatus =
        try {
            val credentials = account.credentials() ?: return ZenSyncStatus.SignedOut
            val snapshot = ZenConnection.open(credentials, transport).readSnapshot()
            // Records that can't be read, or that only say what was deleted, are not "nothing".
            if (snapshot.modified.isEmpty()) ZenSyncStatus.NothingFromDesktop else ZenSyncStatus.Connected(snapshot.summary())
        } catch (e: SyncError) {
            ZenSyncStatus.Failed(reasonOf(e), "${e::class.simpleName}: ${e.message}")
        } catch (e: IOException) {
            ZenSyncStatus.Failed(ZenSyncStatus.Reason.Network, e::class.simpleName.orEmpty())
        }

    fun reasonOf(error: SyncError): ZenSyncStatus.Reason =
        when (error) {
            is SyncError.KeysMissing -> ZenSyncStatus.Reason.KeysMissing
            is SyncError.Auth, is SyncError.KeyNotGiven -> ZenSyncStatus.Reason.SignIn
            else -> ZenSyncStatus.Reason.Other
        }
}
