package dev.zenmobile.browser

import android.app.SearchManager
import android.content.Intent
import dev.zenmobile.browser.pages.Links
import dev.zenmobile.browser.search.SearchEngines

/** What other apps hand over: a link, a shared text or words to search for. Any app may send anything, so only web addresses come out of it. */
internal object Incoming {
    private const val MAX_WORDS = 300

    private val link = Regex("https?://[^\\s<>\"]+", RegexOption.IGNORE_CASE)

    /** The address to open; null when there is nothing for a browser in it. */
    fun address(
        intent: Intent,
        engines: SearchEngines,
    ): String? =
        try {
            when (intent.action) {
                Intent.ACTION_VIEW -> intent.dataString?.takeIf(Links::isWeb)
                Intent.ACTION_SEND -> shared(intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString().orEmpty(), engines)
                Intent.ACTION_WEB_SEARCH -> typed(intent.getStringExtra(SearchManager.QUERY).orEmpty(), engines)
                else -> null
            }
        } catch (_: RuntimeException) {
            // Extras made by another app can fail to be read.
            null
        }

    /** The first link in the text, which often comes with a title; without one the text is searched for. */
    fun shared(
        text: String,
        engines: SearchEngines,
    ): String? = link.findAll(text).map { withoutEnd(it.value) }.firstOrNull(Links::isWeb) ?: typed(text, engines)

    /** The same as when typed in the address bar, except for the browser's own pages. */
    fun typed(
        text: String,
        engines: SearchEngines,
    ): String? = AddressInput.read(text.trim().take(MAX_WORDS), engines)?.uri?.takeIf(Links::isWeb)

    /** Without what belongs to the sentence around the link. */
    private fun withoutEnd(link: String): String {
        val end = link.trimEnd('.', ',', ';', ':', '!', '?', '\'', '“', '”', '»', '…')
        return if (end.endsWith(')') && '(' !in end) withoutEnd(end.dropLast(1)) else end
    }
}
