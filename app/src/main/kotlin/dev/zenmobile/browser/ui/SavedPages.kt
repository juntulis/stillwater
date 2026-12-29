package dev.zenmobile.browser.ui

import dev.zenmobile.browser.model.loginIn
import dev.zenmobile.browser.model.withoutLogin
import dev.zenmobile.sync.SavedPage
import kotlin.math.pow

/** Bookmarks and history, the computer's and the phone's, to be looked through while an address is typed. */
class SavedPages(
    bookmarks: Collection<SavedPage>,
    history: Collection<SavedPage>,
) {
    data class Found(
        val url: String,
        /** Its address when it has none, but nothing one signs in with. */
        val title: String,
        val bookmarked: Boolean,
    ) {
        /** Its address as it is shown: without the scheme, `www.` and what one signs in with. */
        val address: String get() = withoutLogin(url).substringAfter("://").removePrefix("www.")
    }

    /** How the address that is being typed most likely goes on. */
    data class Completion(
        /** What was typed and what comes after it: up to the end of the site, then of each part of the path. */
        val text: String,
        /** What that opens. */
        val url: String,
    ) {
        /** Whether [typed] opens the same. Only the slash after the site may be missing, and the scheme: Gecko finds the right one. */
        fun isAll(typed: String): Boolean {
            val address = typed.substringAfter("://")
            return (text == typed || (text == "$typed/" && address.none { it in "/?#" })) &&
                address.startsWith("www.", ignoreCase = true) == url.substringAfter("://").startsWith("www.")
        }

        /** How it is offered next to [typed]: where only `www.` makes a difference, that has to be seen. */
        fun offeredAs(typed: String): String = if (text.removeSuffix("/") == typed.removeSuffix("/") && !isAll(typed)) url.substringAfter("://") else text
    }

    private class Entry(
        val found: Found,
        /** Its scheme and `www.`; empty when the address can't be completed. */
        val prefix: String,
        val site: String,
        /** The rest of the address, with the site. */
        val address: String,
        val score: Double,
        val visited: Long,
        /** What the typed words are looked for in. */
        val text: String,
    )

    private class Site(
        val name: String,
        /** Where it is visited most: some are only there with `www.`, or only without it. */
        val url: String,
        val score: Double,
        val bookmarked: Boolean,
    )

    /** Made when it is first needed: there may be thousands of them. */
    private val entries by lazy {
        val visited = history.groupBy { it.url }
        val marked = bookmarks.associateBy { it.url }
        // Seen from any later moment, the scores have the same order.
        val newest = history.maxOfOrNull { it.visited } ?: 0
        (marked.keys + visited.keys).map { url ->
            val pages = visited[url].orEmpty().sortedByDescending { it.visited }
            val visits = pages.flatMap { it.visits }.sortedDescending().take(SavedPage.MAX_VISITS)
            // The name may be the address too: Firefox does so with a bookmark of a page that has none.
            val address = withoutLogin(url)
            val title = (listOfNotNull(marked[url]) + pages).firstOrNull { it.title.isNotBlank() }?.title.orEmpty().replaceFirst(loginIn(url), "").trim()
            val (scheme, www, site, path) = ADDRESS.matchEntire(url)?.groupValues?.drop(1) ?: List(4) { "" }
            Entry(
                Found(url, title.ifEmpty { address }, url in marked),
                "$scheme$www".lowercase(),
                site.lowercase(),
                site.lowercase() + path.ifEmpty { "/" },
                visits.sumOf { 2.0.pow((it - newest) / HALF_LIFE_MS) },
                visits.firstOrNull() ?: 0,
                "${plain(title.take(MAX_LENGTH))} ${plain(address.take(MAX_LENGTH))}",
            )
        }
    }

    private val origins by lazy {
        entries.filter { it.prefix.isNotEmpty() }.groupBy { it.prefix + it.site }.map { (url, pages) ->
            Site(pages.first().site, "$url/", pages.sumOf { it.score }, pages.any { it.found.bookmarked })
        }
    }

    /** All there are, by the name. */
    private val named by lazy {
        origins.groupBy { it.name }.mapValues { (name, all) ->
            Site(name, all.maxWith(compareBy({ it.score }, { it.url.startsWith("https:") })).url, all.sumOf { it.score }, all.any { it.bookmarked })
        }
    }

    /** Those worth completing, the most used ones first. */
    private val sites by lazy {
        // As in `PlacesFrecencyRecalculator`: one of the half that is used least was hardly meant.
        val scores = origins.map { it.score }.filter { it > 0 }.sorted()
        val enough = scores.getOrElse((scores.size - 1) / 2) { 0.0 }
        named.values.filter { it.bookmarked || it.score >= enough }.sortedWith(compareByDescending<Site> { it.score }.thenBy { it.name })
    }

    /** Takes a while the first time, so not for the main thread. After that [complete] is quick. */
    fun prepare() {
        sites
    }

    /**
     * As `UrlbarProviderAutofill`: first the site that is used most and, once something of a path is
     * typed, the page. Null when nothing fits, or when it isn't an address that is being typed.
     */
    fun complete(typed: String): Completion? {
        if (typed.length > MAX_LENGTH || typed.any(Char::isWhitespace)) return null
        val (scheme, _, rest) = TYPED.matchEntire(typed)?.destructured ?: return null
        val end = rest.indexOfAny(AFTER_SITE).let { if (it < 0) rest.length else it }
        if (end == 0) return null
        // Capitals make a difference only after the site.
        val asked = rest.substring(0, end).lowercase() + rest.substring(end)
        if (end == rest.length) {
            // Typed in full, a site is meant even if it is hardly used.
            val site = (listOfNotNull(named[asked]) + sites).firstOrNull { it.name.startsWith(asked) && it.url.startsWith(scheme, ignoreCase = true) } ?: return null
            return Completion(typed + site.name.substring(asked.length) + "/", site.url)
        }
        val page =
            entries
                .filter { it.address.startsWith(asked) && it.prefix.isNotEmpty() && it.prefix.startsWith(scheme, ignoreCase = true) }
                .maxWithOrNull(compareBy<Entry> { it.address == asked }.thenBy { it.score }.thenBy { it.visited })
                ?: return null
        // One part of the path at a time.
        val slash = page.address.indexOf('/', asked.length - 1)
        val part = if (slash < 0) page.address else page.address.substring(0, slash + 1)
        return if (part.length > MAX_LENGTH) null else Completion(typed + part.substring(asked.length), page.prefix + part)
    }

    /**
     * Those with every typed word in the name or the address, except the addresses that are offered
     * already: first sites whose address begins so, then the ones that are used most. Takes a while
     * the first time: not for the main thread.
     */
    fun matching(
        typed: String,
        except: Set<String> = emptySet(),
        limit: Int = 5,
    ): List<Found> {
        val words = words(typed)
        if (words.isEmpty()) return emptyList()
        return entries
            .filter { entry -> words.all { it in entry.text } && entry.found.url !in except }
            .sortedWith(compareByDescending<Entry> { it.site.startsWith(words.first()) }.thenByDescending { it.score }.thenByDescending { it.found.bookmarked })
            .take(limit)
            .map { it.found }
    }

    private companion object {
        /** What a longer name or address has further on is hardly what is looked for. */
        const val MAX_LENGTH = 300

        /** A visit counts half as much after a month: `places.frecency.decayRate` */
        const val HALF_LIFE_MS = 30 * 86_400_000.0

        /** One with a name or a password in it isn't completed. */
        val ADDRESS = Regex("""(https?://)(www\.)?([^/?#@\\\s]+)((?:[/?#].*)?)""", RegexOption.IGNORE_CASE)
        val TYPED = Regex("""(https?://)?(www\.)?(.*)""", RegexOption.IGNORE_CASE)
        val AFTER_SITE = charArrayOf('/', '?', '#', ':')
    }
}
