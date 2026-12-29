package dev.zenmobile.browser.search

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.zenmobile.browser.model.writeWhole
import dev.zenmobile.sync.SavedPage
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executor

/**
 * Pages visited on the phone, to be offered while an address is typed. They are kept only on the
 * phone and never sent to the computer. Main thread only; [pages] is observable by Compose.
 */
class PhoneHistory internal constructor(
    private val file: File,
    /** The one thread that reads and writes [file]. */
    private val io: Executor,
    private val main: (() -> Unit) -> Unit,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    /** By the address. What was there before the app was started comes a moment later. */
    var pages by mutableStateOf(emptyMap<String, SavedPage>())
        private set

    /** Nothing may be written over what wasn't read yet. */
    private var ready = false
    private var changed = false
    private var savedAt = 0L

    /** It was cleared, but its file couldn't be deleted: after a restart all of it would be back. */
    var isLeft by mutableStateOf(false)
        private set

    init {
        io.execute {
            val kept = runCatching { read(JSONObject(file.readText())) }.getOrDefault(emptyMap())
            main {
                // Cleared meanwhile, it is gone.
                if (!ready) pages = kept + pages.mapValues { (url, page) -> page.after(kept[url]) }
                ready = true
            }
        }
    }

    /** The user went to a page. Returns whether that is remembered. */
    fun visited(url: String): Boolean {
        if (url.length > MAX_LENGTH || !remembered.matches(url)) return false
        val known = pages + (url to SavedPage(url, url, "", listOf(clock())).after(pages[url]))
        // Not every time: to drop the oldest, they have to be found first.
        pages = if (known.size <= MAX_PAGES + SPARE) known else known.values.sortedByDescending { it.visited }.take(MAX_PAGES).associateBy { it.url }
        changed = true
        return true
    }

    /** What a visited page is called. */
    fun named(
        url: String,
        title: String,
    ) {
        val page = pages[url] ?: return
        val name = title.take(MAX_TITLE)
        if (page.title == name) return
        pages = pages + (url to page.copy(title = name))
        changed = true
    }

    fun clear() {
        pages = emptyMap()
        ready = true
        changed = false
        io.execute {
            val gone = listOf(file, File(file.path + ".new")).map { it.delete() || !it.exists() }.all { it }
            main {
                isLeft = !gone
                // Written over, it is gone as well.
                if (!gone) changed = true
            }
        }
    }

    /** Writes what is new, behind the screen. It is all of it, so not more often than needed unless it has to be [now]. */
    fun save(now: Boolean) {
        if (!ready || !changed || (!now && clock() - savedAt < PAUSE_MS)) return
        changed = false
        savedAt = clock()
        val all = pages
        io.execute {
            val done = writeWhole(file, json(all).toString())
            main { if (done) isLeft = false else changed = true }
        }
    }

    /** Together with what was known of it before. */
    private fun SavedPage.after(earlier: SavedPage?): SavedPage =
        if (earlier == null) this else copy(title = title.ifEmpty { earlier.title }, visits = (visits + earlier.visits).take(SavedPage.MAX_VISITS))

    private companion object {
        const val MAX_PAGES = 5_000
        const val SPARE = 200
        const val PAUSE_MS = 60_000L

        /** `places.history.maxUrlLength` */
        const val MAX_LENGTH = 2_000
        const val MAX_TITLE = 300

        /** A page of the web, without a name or a password in its address. */
        val remembered = Regex("""https?://[^/?#@\\\s]+([/?#].*)?""", RegexOption.IGNORE_CASE)

        /**
         * The file has a format of its own: unlike what is kept of the computer's, it can't be read from
         * anywhere again. Whatever a later version writes, it has to read this one too.
         */
        const val FORMAT = 1

        fun json(pages: Map<String, SavedPage>): JSONObject =
            JSONObject().put("format", FORMAT).put(
                "items",
                JSONObject(
                    pages.mapValues { (url, page) ->
                        // In microseconds, as Firefox writes them.
                        JSONObject().put("title", page.title).put("histUri", url).put("visits", JSONArray(page.visits.map { JSONObject().put("date", it * 1000) }))
                    },
                ),
            )

        fun read(json: JSONObject): Map<String, SavedPage> {
            val items = json.getJSONObject("items")
            return items.keys().asSequence().mapNotNull { url -> items.optJSONObject(url)?.let { pageOf(url, it) } }.associateBy { it.url }
        }

        private fun pageOf(
            url: String,
            item: JSONObject,
        ): SavedPage? {
            val visits = item.optJSONArray("visits") ?: return null
            val times = (0 until visits.length()).mapNotNull { (visits.optJSONObject(it)?.opt("date") as? Number)?.toLong() }.map { it / 1000 }
            return if (times.isEmpty()) null else SavedPage(url, url, item.optString("title"), times.sortedDescending().take(SavedPage.MAX_VISITS))
        }
    }
}
