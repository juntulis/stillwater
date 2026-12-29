package dev.zenmobile.browser.sync

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import dev.zenmobile.sync.Saved
import dev.zenmobile.sync.SavedAnswer
import dev.zenmobile.sync.SavedKind
import dev.zenmobile.sync.SyncError
import org.json.JSONObject
import java.util.concurrent.Executor

/** Where [SavedData] asks what the computer has. Of the background thread. */
internal interface SavedSource {
    /** Whether it can be asked now. */
    val ready: Boolean

    /** What changed since [known]. */
    fun <T : Any> saved(
        kind: SavedKind<T>,
        known: Saved<T>?,
    ): SavedAnswer<T>
}

/**
 * What of one kind the computer has saved in the account: its logins, bookmarks or history. While
 * [wanted], it is kept on the phone, encrypted, and follows the computer. Nothing is ever sent back. Main thread only; the properties are observable by Compose.
 */
class SavedData<T : Any> internal constructor(
    /** Under which it is remembered whether the user wants it. */
    private val name: String,
    private val kind: SavedKind<T>,
    private val file: SecretFile,
    private val settings: SharedPreferences,
    private val source: SavedSource,
    /** The one background thread. */
    private val io: Executor,
    private val main: (() -> Unit) -> Unit,
    private val log: (String) -> Unit,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    enum class State {
        /** It wasn't asked for yet. */
        WAITING,

        /** For the first time. */
        READING,
        HERE,

        /** No device of the account syncs it. */
        OFF,

        /** In a format this app doesn't know. */
        NEWER,
        FAILED,
    }

    /** The user wants it on the phone. As on desktop it comes by itself, until the user says no. */
    var wanted by mutableStateOf(settings.getBoolean(name, true))
        private set

    /** Null until something was read. */
    var saved by mutableStateOf<Saved<T>?>(null)
        private set

    var state by mutableStateOf(State.WAITING)
        private set

    /** Called when what was here isn't any more. */
    internal var onForgotten: () -> Unit = {}

    /** Grows when what was read so far doesn't count any more: late answers are ignored then. */
    @Volatile
    private var turn = 0

    /** What is on the phone was read, if that was possible. */
    private var ready = false
    private val waiting = mutableListOf<() -> Unit>()

    // Of the background thread.
    private var opened = false
    private var failures = 0
    private var known: Saved<T>? = null
    private var told = State.WAITING

    /** After a failure that hardly goes away by itself. */
    private var notBefore = 0L

    init {
        if (wanted) {
            inBackground {
                open()
                if (known != null) show(State.HERE)
            }
        } else {
            ready = true
            // The app was stopped before it could do that.
            io.execute { if (file.left) file.delete() }
        }
    }

    /** Hands over what is on the phone, as soon as that is read. */
    fun whenReady(then: (Saved<T>?) -> Unit) {
        if (ready) then(saved) else waiting += { then(saved) }
    }

    /** What the user doesn't want any more is deleted from the phone. */
    fun want(wanted: Boolean) {
        if (wanted == this.wanted) return
        this.wanted = wanted
        // Given up, it must not come back even if the app is stopped right now.
        settings.edit(commit = !wanted) { putBoolean(name, wanted) }
        forget()
    }

    /** Nobody is signed in: what is here goes, and so does what the user said about it. */
    fun reset() {
        wanted = true
        settings.edit(commit = true) { remove(name) }
        forget()
    }

    /** It was another account's. Whether the user wants such things on the phone stays. */
    fun forget() {
        turn++
        saved = null
        state = State.WAITING
        onForgotten()
        tellReady()
        io.execute {
            file.delete()
            known = null
            told = State.WAITING
            opened = true
            notBefore = 0
        }
    }

    /** Asks whether there is anything new. With [again] even right after a failure. */
    internal fun follow(again: Boolean) {
        if (!wanted) return
        inBackground {
            if (again) notBefore = 0
            if (!source.ready || clock() < notBefore) return@inBackground
            open()
            if (known == null && told != State.OFF && told != State.NEWER) show(State.READING)
            when (val answer = source.saved(kind, known)) {
                SavedAnswer.Same -> show(State.HERE)
                SavedAnswer.Off -> show(State.OFF)
                SavedAnswer.Newer -> show(State.NEWER)
                is SavedAnswer.News -> {
                    known = answer.saved
                    show(State.HERE)
                    if (current) file.write(answer.saved.toJson(kind).toString().toByteArray())
                }
            }
        }
    }

    /** Reads what is on the phone, once. */
    private fun open() {
        if (opened) return
        val text =
            try {
                file.read()?.decodeToString()
            } catch (e: SyncError.Crypto) {
                // The phone's keystore may only be busy, but if it stays so, the file is lost.
                if (++failures < MAX_FAILURES) throw e
                null
            }
        // If it makes no sense, everything is read from the server again.
        known = text?.let { runCatching { Saved.of(JSONObject(it), kind) }.getOrNull() }
        opened = true
    }

    /** One job of the background thread. */
    private inner class Job(private val started: Int) {
        /** Whether anybody still wants it. */
        val current: Boolean get() = turn == started

        /** What is [known], and how things are with it. */
        fun show(state: State) {
            val saved = known
            told = state
            main {
                if (!current) return@main
                this@SavedData.saved = saved
                this@SavedData.state = state
            }
        }
    }

    private fun inBackground(work: Job.() -> Unit) {
        val job = Job(turn)
        io.execute {
            if (!job.current) return@execute
            try {
                job.work()
            } catch (e: Exception) {
                // Only the kind of error: its text could hold something of the account's.
                log("$name: ${e::class.simpleName}")
                notBefore = clock() + PAUSE_MS
                job.show(State.FAILED)
            }
            main { if (job.current) tellReady() }
        }
    }

    private fun tellReady() {
        ready = true
        val now = waiting.toList()
        waiting.clear()
        now.forEach { it() }
    }

    private companion object {
        const val PAUSE_MS = 5 * 60_000L
        const val MAX_FAILURES = 3
    }
}
