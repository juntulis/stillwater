package dev.zenmobile.browser.model

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Keeps [BrowserState] in one file. A crash in the middle of writing leaves the previous version. */
class StateStore(private val file: File) {
    /** The saved state, or null when there is none. An unreadable file is set aside, not overwritten. */
    fun read(): BrowserState? {
        if (!file.exists()) return null
        val state = runCatching { StateJson.decode(file.readText()) }.getOrNull()
        if (state == null) runCatching { replace(file, File(file.path + ".unreadable")) }
        return state
    }

    /** Returns whether it was saved. */
    @Synchronized
    fun write(state: BrowserState): Boolean = writeWhole(file, StateJson.encode(state))
}

/** Writes a file so that a crash in the middle leaves its previous version. Returns whether it was saved. */
internal fun writeWhole(
    file: File,
    text: String,
): Boolean =
    try {
        val new = File(file.path + ".new")
        new.outputStream().use {
            it.write(text.toByteArray())
            it.fd.sync()
        }
        replace(new, file)
        true
    } catch (_: IOException) {
        false
    }

private fun replace(
    from: File,
    to: File,
) {
    Files.move(from.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
}
