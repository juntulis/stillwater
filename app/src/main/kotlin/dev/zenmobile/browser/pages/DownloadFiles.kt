package dev.zenmobile.browser.pages

import android.annotation.SuppressLint
import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.annotation.RequiresApi
import java.io.IOException
import java.io.OutputStream

/** Puts files where the user wants them and finds them there again. Other apps answer for those places: slow, not for the main thread. */
internal class DownloadFiles(private val context: Context) {
    sealed interface Place {
        /** The phone's own folder for them. Only since Android 10 it needs no permission. */
        data object Downloads : Place

        class Folder(val tree: Uri) : Place

        /** The user has just chosen it, and there is an empty file already. */
        class Chosen(val file: Uri) : Place
    }

    private val resolver: ContentResolver = context.contentResolver

    /** An empty file to write to. Null when there can't be one, for example when the folder is gone. */
    fun create(
        place: Place,
        name: String,
        type: String,
    ): Uri? =
        attempt {
            when (place) {
                Place.Downloads -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) inDownloads(name, type) else null
                is Place.Folder -> inFolder(place.tree, name, type)
                is Place.Chosen -> place.file
            }
        }

    /** Until [publish] nobody else sees it, and Android itself deletes what was forgotten so. */
    @RequiresApi(Build.VERSION_CODES.Q)
    private fun inDownloads(
        name: String,
        type: String,
    ): Uri? {
        val all = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val file =
            ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, FileNames.free(name, names(all)))
                put(MediaStore.MediaColumns.MIME_TYPE, type)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
        return resolver.insert(all, file)
    }

    private fun inFolder(
        tree: Uri,
        name: String,
        type: String,
    ): Uri? {
        val id = DocumentsContract.getTreeDocumentId(tree)
        val taken = names(DocumentsContract.buildChildDocumentsUriUsingTree(tree, id))
        return DocumentsContract.createDocument(resolver, DocumentsContract.buildDocumentUriUsingTree(tree, id), type, FileNames.free(name, taken))
    }

    @Throws(IOException::class)
    fun write(file: Uri): OutputStream = resolver.openOutputStream(file, "wt") ?: throw IOException("Nowhere to write")

    /** The whole file is there. */
    fun publish(file: Uri): Boolean =
        !isOfMediaStore(file) || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
            attempt { resolver.update(file, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null) > 0 } == true

    /** Whether nothing is missing from a file the app ended with. [size] is how big it should be, if that was known. */
    fun isWhole(
        file: Uri,
        size: Long?,
    ): Boolean =
        if (isOfMediaStore(file) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            attempt { first(file, MediaStore.MediaColumns.IS_PENDING) } == "0"
        } else {
            size != null && size(file) == size
        }

    fun size(file: Uri): Long? = attempt { first(file, OpenableColumns.SIZE)?.toLongOrNull() }

    /** False when it is still there, or may be. */
    fun delete(file: Uri): Boolean {
        val done = attempt { if (isOfMediaStore(file)) resolver.delete(file, null, null) > 0 else DocumentsContract.deleteDocument(resolver, file) }
        return done == true || (!isThere(file) && !isClosed(file))
    }

    /** We may not even ask about it any more. */
    private fun isClosed(file: Uri): Boolean =
        try {
            resolver.query(file, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.close()
            false
        } catch (e: RuntimeException) {
            e is SecurityException
        }

    /** What the user has chosen may also be an old file of theirs. */
    fun deleteEmpty(file: Uri) {
        if (size(file) == 0L) delete(file)
    }

    fun isThere(file: Uri): Boolean = attempt { resolver.query(file, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { it.moveToFirst() } } == true

    /** What it is really called: whoever keeps it may have changed the name. */
    fun name(file: Uri): String? = attempt { first(file, OpenableColumns.DISPLAY_NAME) }

    fun folderName(tree: Uri): String? = attempt { first(DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree)), OpenableColumns.DISPLAY_NAME) }

    /** Lets us use the file or folder the user has chosen also after the app is started anew. */
    fun hold(chosen: Uri) {
        attempt { resolver.takePersistableUriPermission(chosen, READ_WRITE) }
    }

    /**
     * Gives back all that was held, except the [needed] files and folders and the folders these files
     * are in. They are asked for only when it is known what is held: one more may be chosen meanwhile.
     */
    fun holdOnly(needed: () -> List<Uri>) {
        attempt {
            val all = resolver.persistedUriPermissions.map { it.uri }
            val kept = needed()
            all
                .filter { held -> kept.none { it == held || it.toString().startsWith("$held/") } }
                .forEach { resolver.releasePersistableUriPermission(it, READ_WRITE) }
        }
    }

    /** Whether so much fits on the phone, if need be without what other apps keep only to be faster. */
    // Android's own `getAllocatableBytes` keeps a reserve: with little room left it would refuse small files too.
    @SuppressLint("UsableSpace")
    fun makeRoom(size: Long): Boolean {
        val free = context.getExternalFilesDir(null)?.usableSpace ?: return true
        return size <= free || attempt { context.getSystemService(StorageManager::class.java).allocateBytes(StorageManager.UUID_DEFAULT, size) } != null
    }

    private fun isOfMediaStore(file: Uri): Boolean = file.authority == MediaStore.AUTHORITY

    private fun names(files: Uri): List<String> =
        attempt {
            resolver.query(files, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { rows ->
                buildList { while (rows.moveToNext()) rows.getString(0)?.let(::add) }
            }
        }.orEmpty()

    private fun first(
        file: Uri,
        column: String,
    ): String? = resolver.query(file, arrayOf(column), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }

    /** The apps that answer for the files throw all kinds of things: no permission, no such file, no such app. */
    private fun <T> attempt(action: () -> T?): T? =
        try {
            action()
        } catch (_: IOException) {
            null
        } catch (_: RuntimeException) {
            null
        }

    private companion object {
        const val READ_WRITE = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    }
}
