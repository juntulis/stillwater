package dev.zenmobile.browser.search

import java.net.URLEncoder

/** Somewhere to search. In its addresses [PLACE] is where the words go. */
data class SearchEngine(
    /** Stays the same whatever else is changed. */
    val id: String,
    val name: String,
    val address: String,
    /** Where it tells what others search for. The user's own engines have none. */
    val suggestions: String? = null,
    /** The keywords it comes with, such as `@google`. */
    val given: List<String> = emptyList(),
    /** The user's own one, or empty. */
    val keyword: String = "",
    /** Not offered anywhere, and its keywords don't work. */
    val hidden: Boolean = false,
) {
    /** Added by the user. */
    val own: Boolean get() = given.isEmpty()
    val keywords: List<String> get() = given + listOf(keyword).filter(String::isNotEmpty)

    /** The page with what is found. */
    fun search(words: String): String = address.fill(words)

    /** The address to ask for suggestions, if it has any. */
    fun suggest(words: String): String? = suggestions?.fill(words)

    /** As the user meant it: without stray spaces, and with `https://` when no scheme was typed. */
    fun tidy(): SearchEngine {
        val typed = address.trim()
        return copy(name = name.trim(), address = if (typed.isEmpty() || scheme.containsMatchIn(typed)) typed else "https://$typed", keyword = keyword.trim())
    }

    /** Whether it is on the web, and the words don't choose the site. */
    val onWeb: Boolean get() = web.matches(address)

    // A space as `%20` is right everywhere; `+` only after the `?`.
    private fun String.fill(words: String) = replace(PLACE, URLEncoder.encode(words, "UTF-8").replace("+", "%20"))

    companion object {
        const val PLACE = "%s"
        private val scheme = Regex("^[\\w+.-]+://")
        private val web = Regex("https?://[^\\s/?#%@\\\\]+[/?#]\\S*", RegexOption.IGNORE_CASE)

        /**
         * Those Zen has in Lithuania, with the addresses and keywords of Firefox but without its partner
         * codes. Zen has no default of its own and takes Firefox's, Google; here it is the first one.
         */
        val BUILT_IN =
            listOf(
                SearchEngine("duckduckgo", "DuckDuckGo", "https://duckduckgo.com/?q=%s", "https://ac.duckduckgo.com/ac/?type=list&q=%s", listOf("@duckduckgo", "@ddg")),
                SearchEngine("google", "Google", "https://www.google.com/search?q=%s", "https://www.google.com/complete/search?client=firefox&q=%s", listOf("@google")),
                SearchEngine("bing", "Bing", "https://www.bing.com/search?q=%s", "https://www.bing.com/osjson.aspx?form=OSDJAS&query=%s", listOf("@bing")),
            )
    }
}
