package dev.zenmobile.browser.pages

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.system.ErrnoException
import android.system.OsConstants
import android.webkit.MimeTypeMap
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.net.toUri
import dev.zenmobile.browser.R
import dev.zenmobile.browser.model.writeWhole
import dev.zenmobile.browser.settings.Settings
import dev.zenmobile.browser.settings.Settings.DownloadPlace
import org.json.JSONArray
import org.json.JSONObject
import org.mozilla.geckoview.GeckoWebExecutor
import org.mozilla.geckoview.WebRequest
import org.mozilla.geckoview.WebResponse
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import java.util.concurrent.Executors

/** A file from a site. */
data class Download(
    val id: String,
    val name: String,
    /** Where it comes from, without a name and password; null when that isn't an address of the web. */
    val address: String?,
    /** The origin of the page that gave it or had the link; null when it has none. */
    val page: String?,
    val state: State = State.GOING,
    val got: Long = 0,
    /** Null when it isn't known before everything has come. */
    val size: Long? = null,
    /** The `content:` address of the file; null while there is none, or no more. */
    val file: String? = null,
    /** It was given to who the user is in a container. */
    val inContainer: Boolean = false,
    /** A picture shown in the page. */
    val isImage: Boolean = false,
) {
    enum class State {
        GOING,
        DONE,
        CANCELLED,

        /** The connection was lost. */
        BROKEN,

        /** The connection ended well, but not everything has come. */
        CUT,

        /** The phone has no room for it. */
        FULL,

        /** It can't be written where the user wants it. */
        UNWRITTEN,

        /** The site gave no file. */
        REFUSED,

        /** The app ended. */
        INTERRUPTED,
    }

    val isGoing: Boolean get() = state == State.GOING
    val isDone: Boolean get() = state == State.DONE

    /** Who gives it. */
    val site: String? get() = (address ?: page)?.let(Links::site)

    /** Gecko can only fetch a file as who the user is outside the containers. */
    val canRetry: Boolean get() = !isGoing && !isDone && address != null && !inContainer
}

/** How much of all that is coming is here, 0–1; null when it isn't known. */
internal fun List<Download>.progress(): Float? {
    val size = sumOf { it.size ?: return null }
    return if (size > 0) (sumOf { it.got }.toFloat() / size).coerceIn(0f, 1f) else null
}

/** The newest ones, but always those that are still coming. */
internal fun List<Download>.newest(max: Int): List<Download> {
    val rest = max - count { it.isGoing }
    var kept = 0
    return filter { it.isGoing || kept++ < rest }
}

internal object DownloadsJson {
    fun encode(list: List<Download>): String =
        JSONArray(
            list.map {
                JSONObject()
                    .put("id", it.id)
                    .put("name", it.name)
                    .putOpt("address", it.address)
                    .putOpt("page", it.page)
                    .put("state", it.state.name)
                    .put("got", it.got)
                    .putOpt("size", it.size)
                    .putOpt("file", it.file)
                    .put("inContainer", it.inContainer)
                    .put("isImage", it.isImage)
            },
        ).toString()

    /** Without what can't be read. */
    fun decode(text: String): List<Download> {
        val all = runCatching { JSONArray(text) }.getOrNull() ?: return emptyList()
        return (0 until all.length()).mapNotNull { runCatching { decode(all.getJSONObject(it)) }.getOrNull() }
    }

    private fun decode(json: JSONObject): Download {
        fun text(key: String) = if (json.has(key)) json.getString(key) else null
        return Download(
            id = json.getString("id"),
            name = json.getString("name"),
            address = text("address"),
            page = text("page"),
            state = Download.State.valueOf(json.getString("state")),
            got = json.getLong("got"),
            size = if (json.has("size")) json.getLong("size") else null,
            file = text("file"),
            inContainer = json.getBoolean("inContainer"),
            isImage = json.getBoolean("isImage"),
        )
    }
}

/** Copies all of it. Returns [Download.State.DONE], or what went wrong. */
internal fun copy(
    from: InputStream,
    to: OutputStream,
    /** How much there should be, if it is known. */
    size: Long?,
    isFull: (IOException) -> Boolean,
    /** Told how much is copied. Returns whether to go on. */
    onProgress: (Long) -> Boolean,
): Download.State {
    val buffer = ByteArray(64 * 1024)
    var got = 0L
    while (onProgress(got)) {
        val count =
            try {
                from.read(buffer)
            } catch (_: IOException) {
                return Download.State.BROKEN
            }
        try {
            if (count >= 0) to.write(buffer, 0, count) else to.flush()
        } catch (e: IOException) {
            return if (isFull(e)) Download.State.FULL else Download.State.UNWRITTEN
        }
        if (count < 0) return if (size != null && got < size) Download.State.CUT else Download.State.DONE
        got += count
    }
    return Download.State.CANCELLED
}

/**
 * Keeps a page from filling the phone. Every time the user touches it, it may give one file; for more
 * it has to ask, and what the user answers holds until the next touch or, if it was yes, for that site.
 */
internal class FileLimit {
    enum class Answer { YES, NO, ASK }

    private var isFree = true
    private var isRefused = false
    private var allowed: String? = null

    fun touched() {
        isFree = true
        isRefused = false
    }

    /** May the page at this [origin] give a file now? */
    fun next(origin: String?): Answer =
        when {
            origin != null && origin == allowed -> Answer.YES
            isFree -> Answer.YES.also { isFree = false }
            isRefused -> Answer.NO
            else -> Answer.ASK
        }

    fun answered(
        origin: String?,
        isAllowed: Boolean,
    ) {
        if (isAllowed) allowed = origin else isRefused = true
    }
}

/** Nobody is going to read it. */
internal fun WebResponse.drop() = body.closeQuietly()

private fun InputStream?.closeQuietly() {
    try {
        this?.close()
    } catch (_: IOException) {
        // Nothing was going to be read anyway.
    }
}

private fun WebResponse.header(name: String): String? = headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value

private fun isFull(e: Throwable): Boolean = generateSequence(e) { it.cause }.any { it is ErrnoException && (it.errno == OsConstants.ENOSPC || it.errno == OsConstants.EDQUOT) }

/** Fetches files from sites, keeps them and the list of them. Main thread only. */
class Downloads internal constructor(
    private val context: Context,
    private val settings: Settings,
    /** Tells the user something, maybe about a file that can be opened now. */
    private val say: (text: String, file: Download?) -> Unit,
) {
    /** One attempt to get a file. */
    private class Job(val id: String) {
        @Volatile var isCancelled = false
            private set

        /** How much has come. */
        @Volatile var got = 0L
        var body: InputStream? = null

        /** It isn't put where the user wanted, and that is told instead of anything else. */
        var isMoved = false

        /** A read that waits for the site ends too. */
        fun end() {
            isCancelled = true
            body.closeQuietly()
        }
    }

    /** A file the user has to find a place for. */
    internal inner class Asking(
        internal val downloadId: String,
        val name: String,
        val type: String,
        private val onChosen: (Uri) -> Unit,
    ) {
        /** The answer finds its way back by it, even to a screen that was made anew meanwhile. */
        val id: String = UUID.randomUUID().toString()

        /** Null: the user doesn't want the file any more. */
        fun answer(file: Uri?) {
            if (!asked.remove(this)) return forgetChosen(file)
            if (file == null) cancel(downloadId) else onChosen(file)
        }

        /** The phone has nothing to choose a place with. */
        fun fail() {
            if (asked.remove(this)) jobs[downloadId]?.let { end(it, Download.State.UNWRITTEN) }
        }
    }

    private val files = DownloadFiles(context)
    private val store = File(context.filesDir, "downloads.json")
    private val types = MimeTypeMap.getSingleton().let { FileTypes(it::getExtensionFromMimeType, it::getMimeTypeFromExtension) }
    private val main = Handler(Looper.getMainLooper())

    /** For the files themselves, which may take long. The rest of them wait, and so do their sites. */
    private val workers = Executors.newFixedThreadPool(MAX_AT_ONCE)

    /** For what is short, one after another. Still, a folder in a cloud may keep it waiting. */
    private val clerk = Executors.newSingleThreadExecutor()

    /** For the list: how it is has to be on disk soon. */
    private val writer = Executors.newSingleThreadExecutor()
    private val jobs = mutableMapOf<String, Job>()
    private val asked = mutableStateListOf<Asking>()

    /** The newest first. Observable by Compose, as the rest here. */
    var list by mutableStateOf(DownloadsJson.decode(runCatching { store.readText() }.getOrDefault("")))
        private set

    internal val going: List<Download> get() = list.filter { it.isGoing }

    /** The ids of those that weren't where they were put when the user last [look]ed. */
    var missing by mutableStateOf(emptySet<String>())
        private set

    internal val asking: Asking? get() = asked.firstOrNull()

    /** Whether the user can still be asked if the phone may show how downloads go. */
    internal var mayAskToNotify: Boolean
        get() = !settings.askedToNotify
        set(value) {
            settings.askedToNotify = !value
        }

    /** Shows how it goes while the user is elsewhere; null when nothing keeps the app working. */
    internal var service: DownloadService? = null

    init {
        val left = going
        if (left.isEmpty()) {
            holdNeeded()
        } else {
            list = list.map { if (it.isGoing) it.copy(state = Download.State.INTERRUPTED, file = null) else it }
            clerk.execute {
                val whole = left.mapNotNull(::finish)
                main.post {
                    whole.forEach { done -> change(done.id) { if (state == Download.State.INTERRUPTED) done else this } }
                    save()
                    holdNeeded()
                }
            }
        }
    }

    /** The app ended in the middle of it, or right after, before that was written down. Null when there is no whole file. */
    private fun finish(left: Download): Download? {
        val file = left.file?.toUri() ?: return null
        if (!files.isWhole(file, left.size)) {
            files.delete(file)
            return null
        }
        val size = files.size(file) ?: left.size
        return left.copy(name = files.name(file) ?: left.name, state = Download.State.DONE, got = size ?: 0, size = size)
    }

    /** Takes a file the [page] gives. */
    internal fun take(
        response: WebResponse,
        page: String,
        inContainer: Boolean,
    ) {
        if (Links.target(response.uri) == Links.Target.BLOCKED) return response.drop()
        val address = response.uri.takeIf(Links::isWeb)?.let(::plain)
        begin(add(Download(newId(), nameOf(response), address, Links.origin(page), inContainer = inContainer)), response)
    }

    /** Fetches what a link or a picture of the [page] leads to. Only for pages outside the containers: see [Download.canRetry]. */
    internal fun fetch(
        url: String,
        page: String,
        isImage: Boolean,
    ) {
        if (Links.isWeb(url)) request(add(Download(newId(), FileNames.of(null, url, null, types), plain(url), Links.origin(page), isImage = isImage)), url)
    }

    fun retry(id: String) {
        val address = find(id)?.takeIf { it.canRetry }?.address ?: return
        change(id) { copy(state = Download.State.GOING, got = 0, size = null) }
        request(start(id), address)
    }

    fun cancel(id: String) {
        val job = jobs.remove(id) ?: return
        job.end()
        asked.removeAll { it.downloadId == id }
        change(id) { copy(state = Download.State.CANCELLED, file = null) }
        changed()
    }

    internal fun cancelAll() = jobs.keys.toList().forEach(::cancel)

    /** Takes it off the list; the file stays. */
    fun forget(id: String) = keep { it.id != id }

    /** Takes off all that aren't coming any more. */
    fun clear() = keep { false }

    /** Deletes the file too. */
    fun delete(id: String) {
        val file = find(id)?.takeIf { it.isDone }?.file ?: return forget(id)
        clerk.execute {
            val isGone = files.delete(file.toUri())
            main.post { if (isGone) forget(id) else tell(R.string.pages_download_not_deleted, find(id)?.name.orEmpty()) }
        }
    }

    /** Looks which files are still there: other apps may have moved or deleted them. */
    fun look() {
        val done = list.filter { it.isDone }
        clerk.execute {
            val gone = done.filterNot { download -> download.file?.let { files.isThere(it.toUri()) } == true }.mapTo(HashSet()) { it.id }
            main.post { missing = gone }
        }
    }

    /** From now on files are put into the folder the user has chosen. */
    fun useFolder(tree: Uri) {
        // First, or [holdNeeded] may think that nobody needs it.
        settings.downloadFolder = tree.toString()
        files.hold(tree)
        settings.downloadFolderName = tree.lastPathSegment.orEmpty().substringAfterLast(':').substringAfterLast('/')
        settings.downloadPlace = DownloadPlace.FOLDER
        holdNeeded()
        clerk.execute {
            val name = files.folderName(tree) ?: return@execute
            main.post { if (settings.downloadFolder == tree.toString()) settings.downloadFolderName = name }
        }
    }

    /** Nobody waits for this place any more: the app has ended meanwhile, or the file was cancelled. */
    internal fun forgetChosen(file: Uri?) {
        if (file != null) clerk.execute { files.deleteEmpty(file) }
    }

    private fun add(new: Download): Job {
        list = (listOf(new) + list).newest(MAX_LIST)
        return start(new.id)
    }

    private fun start(id: String): Job {
        val job = Job(id)
        jobs[id] = job
        DownloadService.start(context)
        changed()
        return job
    }

    private fun request(
        job: Job,
        address: String,
    ) {
        val download = find(job.id) ?: return
        val page = download.page
        // What a safe page leads to mustn't come in a way others could change it.
        val isSafe = settings.engine.httpsOnly || page?.startsWith("https:") == true
        val url = if (isSafe) address.replace(Regex("^http:", RegexOption.IGNORE_CASE), "https:") else address
        // The page shows a picture of another site without telling that site who the user is there, and so do we.
        val isStrange = download.isImage && Links.owner(url) != page?.let(Links::owner)
        val request = WebRequest.Builder(url).apply { if (page != null) referrer("$page/") }.build()
        GeckoWebExecutor(Engine.runtime(context, settings.engine))
            .fetch(request, if (isStrange) GeckoWebExecutor.FETCH_FLAGS_ANONYMOUS else GeckoWebExecutor.FETCH_FLAGS_NONE)
            .accept({ response ->
                val type = response?.header(TYPE)
                when {
                    response == null -> end(job, Download.State.REFUSED)
                    (isSafe && !response.uri.startsWith("https:")) || (download.isImage && FileNames.plain(type) == "text/html") || FileNames.isPageInstead(download.name, type, types) -> {
                        response.drop()
                        end(job, Download.State.REFUSED)
                    }
                    else -> begin(job, response)
                }
            }, { end(job, Download.State.BROKEN) })
    }

    private fun begin(
        job: Job,
        response: WebResponse,
    ) {
        if (jobs[job.id] !== job) return response.drop()
        job.body = response.body
        // Without a status it isn't from the web but from the page itself.
        if (response.body == null || (response.statusCode != 0 && response.statusCode !in 200..299)) return end(job, Download.State.REFUSED)
        response.setReadTimeoutMillis(READ_TIMEOUT_MS)
        // Gecko unpacks what was packed for the way: then the length told isn't that of the file.
        val isPacked = response.header("Content-Encoding").let { it != null && !it.trim().equals("identity", ignoreCase = true) }
        val size = response.header("Content-Length")?.trim()?.toLongOrNull()?.takeIf { it >= 0 && !isPacked }
        change(job.id) { copy(name = nameOf(response), size = size) }
        place(job)
    }

    private fun place(job: Job) {
        val name = find(job.id)?.name ?: return
        when (settings.downloadPlace) {
            DownloadPlace.DOWNLOADS -> write(job, DownloadFiles.Place.Downloads)
            DownloadPlace.FOLDER -> write(job, DownloadFiles.Place.Folder(settings.downloadFolder.toUri()))
            DownloadPlace.ASK -> asked += Asking(job.id, name, FileNames.type(name, types)) { write(job, DownloadFiles.Place.Chosen(it)) }
        }
    }

    private fun write(
        job: Job,
        place: DownloadFiles.Place,
    ) {
        val download = find(job.id) ?: return
        val body = job.body ?: return
        workers.execute {
            if (job.isCancelled) {
                if (place is DownloadFiles.Place.Chosen) files.deleteEmpty(place.file)
                return@execute
            }
            // Other places may be on a card or in a cloud.
            if (place == DownloadFiles.Place.Downloads && download.size != null && !files.makeRoom(download.size)) {
                main.post { end(job, Download.State.FULL) }
                return@execute
            }
            val file = files.create(place, download.name, FileNames.type(download.name, types))
            if (file == null) {
                main.post { noPlace(job, place) }
                return@execute
            }
            main.post { begun(job, file, isChosen = place is DownloadFiles.Place.Chosen) }
            var state = fill(file, body, job, download.size)
            if (state == Download.State.DONE && !files.publish(file)) state = Download.State.UNWRITTEN
            when {
                state == Download.State.DONE -> Unit
                // It may be an old file of the user that couldn't even be opened.
                place is DownloadFiles.Place.Chosen && job.got == 0L -> files.deleteEmpty(file)
                else -> files.delete(file)
            }
            val name = if (state == Download.State.DONE) files.name(file) else null
            main.post { end(job, state, file.takeIf { state == Download.State.DONE }, name) }
        }
    }

    /** On a worker's thread. */
    private fun fill(
        file: Uri,
        body: InputStream,
        job: Job,
        size: Long?,
    ): Download.State {
        var told = SystemClock.elapsedRealtime()
        return try {
            files.write(file).use { out ->
                copy(body, out, size, ::isFull) { got ->
                    job.got = got
                    val now = SystemClock.elapsedRealtime()
                    if (now - told >= PROGRESS_MS) {
                        told = now
                        main.post { progressed(job) }
                    }
                    !job.isCancelled
                }
            }
        } catch (e: IOException) {
            if (isFull(e)) Download.State.FULL else Download.State.UNWRITTEN
        } catch (_: RuntimeException) {
            // Another app may keep the place, and it may refuse in its own way.
            Download.State.UNWRITTEN
        }
    }

    /** The [file] is there, but empty yet. */
    private fun begun(
        job: Job,
        file: Uri,
        isChosen: Boolean,
    ) {
        if (jobs[job.id] !== job) return
        // Remembered, so that it can be deleted if the app ends before the file does.
        change(job.id) { copy(file = file.toString()) }
        if (isChosen) clerk.execute { files.hold(file) }
        if (!job.isMoved) tell(R.string.pages_download_started, find(job.id)?.name.orEmpty())
        changed()
    }

    private fun progressed(job: Job) {
        if (jobs[job.id] !== job) return
        change(job.id) { copy(got = job.got) }
        service?.changed()
    }

    /** Files go to the usual place from now on: the folder is gone, or it isn't ours to use any more. */
    private fun noPlace(
        job: Job,
        place: DownloadFiles.Place,
    ) {
        if (place !is DownloadFiles.Place.Folder) return end(job, Download.State.UNWRITTEN)
        if (settings.downloadPlace == DownloadPlace.FOLDER && settings.downloadFolder == place.tree.toString()) {
            tell(R.string.pages_download_folder_gone, settings.downloadFolderName)
            settings.downloadPlace = Settings.usualDownloadPlace
            settings.downloadFolder = ""
            job.isMoved = true
        }
        if (jobs[job.id] === job) place(job)
    }

    private fun end(
        job: Job,
        state: Download.State,
        file: Uri? = null,
        name: String? = null,
    ) {
        job.end()
        if (jobs[job.id] !== job) {
            // It was cancelled when everything was done already.
            if (file != null) clerk.execute { files.delete(file) }
            return
        }
        jobs -= job.id
        change(job.id) { copy(name = name ?: this.name, state = state, got = job.got, size = if (state == Download.State.DONE) job.got else size, file = file?.toString()) }
        changed()
        val download = find(job.id) ?: return
        service?.ended(download)
        if (state != Download.State.DONE) tell(R.string.pages_download_failed, download.name) else if (!job.isMoved) tell(R.string.pages_download_done, download.name, download)
    }

    /** What kind of file it is. The site's word isn't taken for it. */
    fun type(download: Download): String = FileNames.type(download.name, types)

    private fun nameOf(response: WebResponse): String = FileNames.of(response.header("Content-Disposition"), response.uri, response.header(TYPE), types)

    private fun find(id: String): Download? = list.firstOrNull { it.id == id }

    private fun change(
        id: String,
        edit: Download.() -> Download,
    ) {
        list = list.map { if (it.id == id) it.edit() else it }
    }

    private fun keep(isNeeded: (Download) -> Boolean) {
        list = list.filter { it.isGoing || isNeeded(it) }
        save()
        holdNeeded()
    }

    private fun changed() {
        save()
        service?.changed()
    }

    private fun save() {
        val text = DownloadsJson.encode(list)
        writer.execute { writeWhole(store, text) }
    }

    private fun holdNeeded() = clerk.execute { files.holdOnly { (list.mapNotNull { it.file } + settings.downloadFolder).filter(String::isNotEmpty).map(String::toUri) } }

    private fun tell(
        @StringRes text: Int,
        name: String,
        file: Download? = null,
    ) = say(context.getString(text, name), file)

    private fun newId() = UUID.randomUUID().toString()

    /** What may be written down. */
    private fun plain(url: String) = Links.withoutUser(url).substringBefore('#')

    private companion object {
        const val TYPE = "Content-Type"
        const val MAX_AT_ONCE = 5
        const val MAX_LIST = 100
        const val PROGRESS_MS = 500L

        /** On the way there may be a tunnel. */
        const val READ_TIMEOUT_MS = 120_000L
    }
}
