package dev.zenmobile.browser.sync

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import dev.zenmobile.browser.model.writeWhole
import dev.zenmobile.sync.PoliteTransport
import dev.zenmobile.sync.Saved
import dev.zenmobile.sync.SavedKind
import dev.zenmobile.sync.SyncDevice
import dev.zenmobile.sync.SyncError
import dev.zenmobile.sync.Written
import dev.zenmobile.sync.ZenConnection
import dev.zenmobile.sync.ZenSnapshot
import dev.zenmobile.sync.ZenSummary
import dev.zenmobile.sync.ZenSyncCheck
import dev.zenmobile.sync.ZenSyncStatus
import dev.zenmobile.sync.ZenView
import dev.zenmobile.sync.ZenWatch
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors

/** What the last complete look at the computer's side found. */
data class SyncReport(
    /** When, in epoch milliseconds. */
    val at: Long,
    val summary: ZenSummary,
    /** Whether Zen on the computer syncs its ordinary tabs too, not only pinned ones; null when it doesn't say. */
    val openTabs: Boolean?,
    /** The version of the format on the server; null when it isn't declared. */
    val version: Int?,
    /** When the server last got something, in epoch milliseconds. */
    val sent: Long? = null,
    /** How many devices the account's Sync knows of; this phone is one of them since it began to send. */
    val devices: Int? = null,
)

enum class SyncProblem {
    NETWORK,
    SIGN_IN,

    /** Signed in to, but not with the account's password, so its data can't be opened. */
    NO_PASSWORD,
    NOTHING_THERE,
    KEYS_MISSING,
    OTHER,
}

/**
 * Looks at what Zen on the computer has put on the account's Sync server and, only if the user turned
 * that on, puts there what was done on the phone. The computer's passwords, bookmarks and history are
 * only read, each unless the user doesn't want it here. Main thread only; the network is used behind it. Its
 * properties are observable by Compose.
 */
class ComputerSync(
    private val context: Context,
    private val account: MozillaAccount,
    private val owner: Owner,
) {
    interface Owner {
        /** Shows the page where the user signs in. */
        fun onSignInPage(url: String)

        /** Signing in is over, well or not: its page isn't needed any more. */
        fun onSignInOver(signedIn: Boolean)

        /** Everything the server holds now. */
        fun onComputerSeen(snapshot: ZenSnapshot)

        /** Asked again, the server holds the same as the last time. */
        fun onComputerSame()

        /** What was done here can't be undone any more, and what waited for that is taken over now. */
        fun settle()

        /** What was done here that the server doesn't have and takes; null while that isn't known. See [toSend]. */
        fun changes(
            view: ZenView,
            openTabs: Boolean,
            splits: Boolean,
        ): ToSend?

        /** These of [changes] are about to be sent, but not before [then] is told that this is remembered. */
        fun onSending(
            changes: ToSend,
            records: Map<String, JSONObject>,
            then: (saved: Boolean) -> Unit,
        )

        /** These, maybe not all of them, got there; this is what the server holds now. */
        fun onSent(
            records: Map<String, JSONObject>,
            now: ZenSnapshot,
        )

        /** Only what the computer has should be here from now on; [then] is told whether that is remembered. */
        fun onReplace(
            now: ZenSnapshot,
            then: (saved: Boolean) -> Unit,
        )

        /** The account was left: what was seen there doesn't count any more. */
        fun onSignedOut()
    }

    private val settings = context.getSharedPreferences("sync", Context.MODE_PRIVATE)

    /** What the computer had before this phone ever wrote there, should anything go wrong. */
    private val copy = File(context.noBackupFilesDir, "computer-before.json")
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    /** Grows when the account changes, so that late answers about the old one are ignored. */
    private var era = 0
    private var visible = false
    private val again = Runnable { look() }
    private val soon =
        Runnable {
            sendsSoon = false
            if (sending && changes() != null) later(0)
        }

    /** [soon] is about to run. */
    private var sendsSoon = false
    private val transport = PoliteTransport()

    /** Of the background thread. */
    private val watch = ZenWatch(::connect)

    /** Right after a look nothing more has to be asked to know whether anything changed. */
    private val source =
        object : SavedSource {
            override val ready: Boolean get() = watch.ready && !quiet

            override fun <T : Any> saved(
                kind: SavedKind<T>,
                known: Saved<T>?,
            ) = watch.saved(kind, known)
        }

    val logins = savedData("logins", SavedKind.LOGINS)
    val bookmarks = savedData("bookmarks", SavedKind.BOOKMARKS)
    val history = savedData("history", SavedKind.HISTORY)
    private val savedData = listOf(logins, bookmarks, history)

    /** The user asked for everything: what failed not long ago is tried again too. */
    private var savedAgain = false

    /** What the server held when it was last asked. */
    private var view by mutableStateOf<ZenView?>(null)

    /** Grows when the user takes back the permission to send: what is being sent stops there. */
    @Volatile
    private var turn = 0

    /** The account's list of devices was seen to, well or not. */
    @Volatile
    private var introduced = false

    /** Something is being asked right now, shown or not. */
    private var looking = false

    var signedIn by mutableStateOf(account.signedIn && !settings.getBoolean(LEAVING, false))
        private set

    /** Null until [learnProfile] is answered. */
    var profile by mutableStateOf<AccountProfile?>(null)
        private set

    /** The sign-in page is being prepared, is open, or its answer is being checked. */
    var signingIn by mutableStateOf(false)
        private set

    /** Everything is being read because the user asked for it, or for the first time. */
    var running by mutableStateOf(false)
        private set

    /** The last success. */
    var report by mutableStateOf<SyncReport?>(null)
        private set

    /** Why the last attempt failed; null after a success. */
    var problem by mutableStateOf<SyncProblem?>(null)
        private set

    /** What is done on the phone is done on the computer too. */
    var sending by mutableStateOf(signedIn && settings.getBoolean(SENDING, false))
        private set

    /** Tabs shown side by side here are shown so on the computer too. Counts only while [sending]. */
    var sendingSplits by mutableStateOf(sending && settings.getBoolean(SPLITS, false))
        private set

    /** What the user has to agree to before that; null when nothing is asked. */
    var splitsProposal by mutableStateOf<SendingPlan?>(null)
        private set

    /** The user says that desktop syncs its ordinary tabs. Counts only while desktop itself says nothing. */
    private var openTabs = settings.getBoolean(OPEN_TABS, false)

    /** What the user has to agree to before the phone sends anything; null when nothing is asked. */
    var proposal by mutableStateOf<Proposal?>(null)
        private set

    /** When something was last sent, in epoch milliseconds; null since the app was started. */
    var sentAt by mutableStateOf<Long?>(null)
        private set

    /** The computer's side is known, and is of the kind this app can write. */
    val canSend: Boolean get() = view.let { it != null && it.writable && it.snapshot.records.isNotEmpty() }

    init {
        // The app was stopped in the middle of it.
        if (settings.getBoolean(LEAVING, false)) leave()
        if (!signedIn) savedData.forEach { it.reset() }
    }

    /** The app came to the screen: from now on it keeps looking, now and then. */
    fun start() {
        visible = true
        later((report?.at ?: 0) + FRESH_MS - System.currentTimeMillis())
    }

    /** The app leaves the screen. Android soon stops it there, so what was done is sent at once. */
    fun stop() {
        visible = false
        main.removeCallbacks(again)
        main.removeCallbacks(soon)
        sendsSoon = false
        if (!sending) return
        owner.settle()
        if (!quiet && changes() != null) look()
    }

    /** The user did something here that the computer may have to know. */
    fun changed() {
        if (!sending || !visible || sendsSoon) return
        sendsSoon = true
        main.postDelayed(soon, SOON_MS)
    }

    /** Asks the user whether to send, with [proposal]. */
    fun proposeSending() {
        val view = view ?: return
        owner.settle()

        fun plan(openTabs: Boolean) = view.plan(openTabs, splits = false)
        proposal = Proposal(view.openTabs, plan(openTabs = false), plan(openTabs = true), complete = view.snapshot.unreadable.isEmpty())
    }

    fun dismissProposal() {
        proposal = null
    }

    /** Asks the user whether to send what is shown side by side too, with [splitsProposal]. */
    fun proposeSplits() {
        val view = view ?: return
        if (!sending) return
        owner.settle()
        splitsProposal = view.plan(openTabs, splits = true)
    }

    fun dismissSplits() {
        splitsProposal = null
    }

    /** The user agreed to it, or doesn't want it any more. */
    fun sendSplits(send: Boolean) {
        splitsProposal = null
        if (send && !sending) return
        sendingSplits = send
        settings.edit { putBoolean(SPLITS, send) }
        if (send) look()
    }

    /** What sending would do now. What waits only until everything can be read has to be told too. */
    private fun ZenView.plan(
        openTabs: Boolean,
        splits: Boolean,
    ): SendingPlan {
        val readable = ZenView(snapshot.copy(unreadable = emptySet()), this.openTabs, version, devices)
        return SendingPlan.of(owner.changes(readable, openTabs, splits)?.records.orEmpty(), snapshot)
    }

    /**
     * What the user agreed to. The user may say [openTabs] when desktop itself doesn't: that it syncs
     * them. With [replacing] the phone first forgets what the computer doesn't have.
     */
    fun startSending(
        openTabs: Boolean,
        replacing: Boolean,
    ) {
        proposal = null
        val view = view ?: return
        if (replacing && view.snapshot.unreadable.isNotEmpty()) return
        val started = era

        fun begin() {
            introduced = false
            setSending(true, openTabs)
            look()
        }
        // Were it allowed first and the app stopped, what the user has just given up would be sent.
        if (replacing) owner.onReplace(view.snapshot) { saved -> if (saved && era == started) begin() } else begin()
    }

    fun stopSending() = setSending(false)

    private fun setSending(
        sending: Boolean,
        openTabs: Boolean = false,
    ) {
        if (!sending) turn++
        this.sending = sending
        this.openTabs = openTabs
        if (!sending) {
            sendingSplits = false
            splitsProposal = null
        }
        settings.edit {
            putBoolean(SENDING, sending)
            putBoolean(OPEN_TABS, openTabs)
            if (!sending) remove(SPLITS)
        }
    }

    /** Whether the user wants [data] on the phone. */
    fun want(
        data: SavedData<*>,
        wanted: Boolean,
    ) {
        data.want(wanted)
        if (wanted) refresh()
    }

    /** Asks who is signed in, unless that is known. If it fails, it only isn't shown. */
    fun learnProfile() {
        if (!signedIn || profile != null) return
        val started = era
        io.execute {
            val found =
                try {
                    account.profile()
                } catch (e: Exception) {
                    Log.w("Sync", "profile: ${e::class.simpleName}")
                    null
                }
            main.post { if (era == started) profile = found }
        }
    }

    /** Reads everything now, changed or not. */
    fun refresh() {
        if (!signedIn) return
        running = true
        savedAgain = true
        look()
    }

    private fun look() {
        main.removeCallbacks(again)
        if (!signedIn || looking) return
        looking = true
        if (report == null && problem == null) running = true
        val whole = running
        inBackground({ Look(watch.look(whole)) }) { look ->
            if (look != null) take(look.view)
            if (look == null || !send(whole)) done(whole)
        }
    }

    private fun done(
        whole: Boolean,
        written: Written? = null,
        more: Boolean = false,
    ) {
        looking = false
        if (whole) running = false
        when {
            // The user may have asked for everything meanwhile.
            running -> look()
            written?.conflict == true -> later(SOON_MS)
            more && sending -> look()
            else -> {
                // If the look failed, they notice.
                savedData.forEach { it.follow(savedAgain) }
                savedAgain = false
                later()
            }
        }
    }

    /** Right after a look, when everything the computer did is known. Returns whether [done] is still to come. */
    private fun send(whole: Boolean): Boolean {
        val view = view
        if (view == null || !sending || !view.writable || quiet) return false
        val changes = changes()
        if (changes == null && introduced) return false
        val records = changes?.records.orEmpty()
        // Not too many at once: in between it is seen whether the computer still agrees.
        val part = records.entries.take(maxOf(PART, changes?.together ?: 0)).associate { it.toPair() }
        val openTabs = openTabs
        val started = era
        val turn = turn

        fun write() =
            inBackground({ Sent(if (part.isEmpty()) null else write(view, part, changes?.together ?: 0, openTabs, turn)).also { if (this.turn == turn) introduce() } }) { sent ->
                val written = sent?.written
                if (written != null) {
                    this.view = written.view
                    if (written.records.isNotEmpty()) sentAt = System.currentTimeMillis()
                    owner.onSent(written.records, written.view.snapshot)
                }
                done(whole, written, more = part.size < records.size && written?.records?.size == part.size)
            }
        if (changes == null) {
            write()
        } else {
            owner.onSending(changes, part) { saved -> if (era == started) if (saved) write() else done(whole) }
        }
        return true
    }

    /** What is to be sent and may be; null when there is nothing. */
    private fun changes(): ToSend? = view?.let { owner.changes(it, openTabs, sendingSplits) }?.takeIf { it.records.isNotEmpty() }

    /** In the background. */
    private fun write(
        view: ZenView,
        changes: Map<String, JSONObject>,
        together: Int,
        openTabs: Boolean,
        turn: Int,
    ): Written {
        if (!copy.exists() && !writeWhole(copy, JSONObject(view.snapshot.cleartexts).toString())) throw SyncError.Protocol("no room for a copy")
        return watch.write(changes, openTabs, together) { this.turn == turn }
    }

    /**
     * In the background. Zen looks at the server more often once it knows of another device. If that
     * fails, it is only slower.
     */
    private fun introduce() {
        if (introduced) return
        introduced = true
        try {
            val id = settings.getString(DEVICE, null) ?: SyncDevice.newId().also { settings.edit { putString(DEVICE, it) } }
            val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
            account.deviceId()?.let { watch.introduce(SyncDevice(id, MozillaAccount.DEVICE_NAME, it, version, context.packageName)) }
        } catch (e: Exception) {
            failed(SyncProblem.OTHER, e)
        }
    }

    private fun take(seen: ZenView?) {
        if (seen != null) view = seen
        problem = if (view?.snapshot?.modified.isNullOrEmpty()) SyncProblem.NOTHING_THERE else null
        if (seen != null) {
            report = reportOf(seen)
            owner.onComputerSeen(seen.snapshot)
            // The user has to agree to what is there now.
            if (proposal != null) if (canSend) proposeSending() else dismissProposal()
            if (splitsProposal != null) if (canSend) proposeSplits() else dismissSplits()
        } else {
            report = report?.copy(at = System.currentTimeMillis())
            owner.onComputerSame()
        }
    }

    /** Opens the sign-in page. Also for signing in again, when the account asks for that. */
    fun signIn() {
        signingIn = true
        inBackground(account::beginSignIn) { page ->
            if (page != null) {
                owner.onSignInPage(page)
            } else {
                signingIn = false
                owner.onSignInOver(signedIn = false)
            }
        }
    }

    /** The user left the sign-in page. */
    fun cancelSignIn() {
        signingIn = false
    }

    /** Whether the address a page goes to is the answer to [signIn]; then it is taken care of here. */
    fun takesAnswer(url: String): Boolean {
        if (!signingIn || !account.isAnswer(url)) return false
        // It may be another account: nothing seen or allowed so far counts, and nobody looks until it is known.
        era++
        forgetView()
        savedData.forEach { it.forget() }
        looking = true
        inBackground({
            // First, so that it holds even if the app is stopped right after signing in.
            if (!forgetPermission()) throw SyncError.Protocol("no room")
            account.finishSignIn(url)
            watch.forget()
        }) { done ->
            signingIn = false
            looking = false
            owner.onSignInOver(signedIn = done != null)
            if (done != null) signedIn = true
            // If it failed, the account from before may still be there.
            refresh()
        }
        return true
    }

    /** In the background. Returns whether that is on disk, which the Kotlin way of editing doesn't tell. */
    @SuppressLint("UseKtx")
    private fun forgetPermission(): Boolean = settings.edit().putBoolean(SENDING, false).commit() && (copy.delete() || !copy.exists())

    /** What was brought from the computer stays on the phone. */
    fun signOut() {
        era++
        signedIn = false
        signingIn = false
        looking = false
        running = false
        report = null
        problem = null
        main.removeCallbacks(again)
        forgetView()
        savedData.forEach { it.reset() }
        owner.onSignedOut()
        settings.edit(commit = true) { putBoolean(LEAVING, true) }
        leave()
    }

    private fun leave() =
        io.execute {
            watch.forget()
            account.signOut()
            copy.delete()
            settings.edit(commit = true) { remove(LEAVING) }
        }

    /** What was seen in the account so far doesn't count any more, nor what the user allowed there. */
    private fun forgetView() {
        view = null
        profile = null
        proposal = null
        sentAt = null
        introduced = false
        setSending(false)
    }

    private fun later() =
        later(
            when (problem) {
                null, SyncProblem.NETWORK, SyncProblem.NOTHING_THERE -> REPEAT_MS
                else -> TROUBLE_MS
            },
        )

    /** Looks again after [pause], but not before the servers want to be asked. */
    private fun later(pause: Long) {
        main.removeCallbacks(again)
        if (visible && signedIn) main.postDelayed(again, maxOf(pause, transport.quietUntil - System.currentTimeMillis(), 0))
    }

    /** The servers asked to be left alone for a while. */
    private val quiet: Boolean get() = transport.quietUntil > System.currentTimeMillis()

    private fun <T : Any> savedData(
        name: String,
        kind: SavedKind<T>,
    ) = SavedData(name, kind, SecretFile(File(context.noBackupFilesDir, name), KeystoreKey(name)), settings, source, io, { main.post(it) }, { Log.w("Sync", it) })

    /** A successful look; [view] is null when nothing changed. */
    private class Look(val view: ZenView?)

    /** A successful turn at writing; [written] is null when there was nothing to write. */
    private class Sent(val written: Written?)

    private fun reportOf(view: ZenView) =
        SyncReport(
            at = System.currentTimeMillis(),
            summary = view.snapshot.summary(),
            openTabs = view.openTabs,
            version = view.version,
            sent = view.snapshot.lastModified?.let { (it * 1000).toLong() },
            devices = view.devices,
        )

    private fun connect(): ZenConnection =
        try {
            open()
        } catch (_: SyncError.Auth) {
            // The token may only be old.
            account.forgetToken()
            open()
        }

    private fun open(): ZenConnection = ZenConnection.open(runBlocking { account.credentials() } ?: throw SyncError.Auth("signed out"), transport)

    /** Runs [work] off the main thread and hands over what it returned; null if it failed, with [problem] set. */
    private fun <T : Any> inBackground(
        work: () -> T,
        done: (T?) -> Unit,
    ) {
        val started = era
        io.execute {
            var failure: SyncProblem? = null
            val result =
                try {
                    work()
                } catch (e: IOException) {
                    failure = failed(SyncProblem.NETWORK, e)
                    null
                } catch (e: SyncError) {
                    failure = failed(problemOf(e), e)
                    null
                } catch (e: Exception) {
                    // Whatever the server sends, the browser itself must go on.
                    failure = failed(SyncProblem.OTHER, e)
                    null
                }
            main.post {
                if (era != started) return@post
                if (failure != null) problem = failure
                done(result)
            }
        }
    }

    private fun problemOf(error: SyncError): SyncProblem =
        when (ZenSyncCheck.reasonOf(error)) {
            ZenSyncStatus.Reason.KeysMissing -> SyncProblem.KEYS_MISSING
            ZenSyncStatus.Reason.Network -> SyncProblem.NETWORK
            ZenSyncStatus.Reason.SignIn -> if (error is SyncError.KeyNotGiven) SyncProblem.NO_PASSWORD else SyncProblem.SIGN_IN
            ZenSyncStatus.Reason.Other -> SyncProblem.OTHER
        }

    /**
     * Only the kind of error goes to the log: its text could hold an address of the account's data.
     * Refusals are told whole: their texts are this app's own.
     */
    private fun failed(
        problem: SyncProblem,
        error: Exception,
    ): SyncProblem {
        val text = if (error is SyncError.Auth || error is SyncError.Http) ", ${error.message}" else ""
        Log.w("Sync", "$problem: ${error::class.simpleName}$text")
        return problem
    }

    private companion object {
        const val FRESH_MS = 5_000L
        const val REPEAT_MS = 20_000L

        /** One thing done here is often followed by another. */
        const val SOON_MS = 3_000L

        /** After a failure that hardly goes away by itself. */
        const val TROUBLE_MS = 5 * 60_000L

        /** Records written after one look. */
        const val PART = 20

        /** The user left the account, but the phone hasn't forgotten it yet. */
        const val LEAVING = "leaving"
        const val SENDING = "sending"
        const val OPEN_TABS = "openTabs"
        const val SPLITS = "splits"

        /** This phone's id among the devices of Sync. */
        const val DEVICE = "device"
    }
}
