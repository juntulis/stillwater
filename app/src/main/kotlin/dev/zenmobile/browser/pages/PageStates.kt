package dev.zenmobile.browser.pages

import android.os.Handler
import android.os.Looper
import android.util.AtomicFile
import android.util.Log
import org.mozilla.geckoview.GeckoSession.SessionState
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.Executors

/** Page histories on disk, one file per tab that [has] one. Files are touched on one background thread, in the order asked. */
internal class PageStates(
    private val directory: File,
    private val has: (tabId: String) -> Boolean,
) {
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    /** Tabs that were closed, or whose history stays off the disk: Gecko may still hand over more of it. */
    private val deleted = HashSet<String>()

    /** Calls [onRead] later on the main thread, with null when there is no usable history. */
    fun read(
        tabId: String,
        onRead: (SessionState?) -> Unit,
    ) = io.execute {
        // It may come back from the computer.
        deleted -= tabId
        val state =
            try {
                SessionState.fromString(String(file(tabId).readFully()))
            } catch (_: IOException) {
                null
            }
        main.post { onRead(state) }
    }

    /** Returns whether the tab has a history on disk at all. */
    fun write(
        tabId: String,
        state: SessionState,
    ): Boolean {
        if (!has(tabId)) return false
        io.execute { save(tabId, state) }
        return true
    }

    private fun save(
        tabId: String,
        state: SessionState,
    ) {
        if (tabId in deleted) return
        // Gecko's toString() may return null, which Kotlin doesn't expect; appended, that is "null".
        val text = StringBuilder().append(state).toString()
        if (text == "null") return
        val file = file(tabId)
        try {
            directory.mkdirs()
            val stream = file.startWrite()
            try {
                stream.write(text.toByteArray())
                file.finishWrite(stream)
            } catch (e: IOException) {
                file.failWrite(stream)
                throw e
            }
        } catch (e: IOException) {
            Log.w("Pages", "Page history not saved", e)
        }
    }

    fun delete(tabId: String) =
        io.execute {
            deleted += tabId
            file(tabId).delete()
        }

    fun keepOnly(tabIds: Set<String>) =
        io.execute {
            val names = tabIds.mapTo(HashSet(), ::hashed)
            // AtomicFile adds its own endings to the names.
            directory.listFiles()?.filter { it.name.substringBefore('.') !in names }?.forEach(File::delete)
        }

    private fun file(tabId: String) = AtomicFile(File(directory, hashed(tabId)))
}

/** A name that is safe for a file, whatever the text. */
internal fun hashed(text: String): String =
    MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).toHexString()
