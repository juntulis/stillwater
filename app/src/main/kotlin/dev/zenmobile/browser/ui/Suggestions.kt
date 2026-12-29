package dev.zenmobile.browser.ui

import dev.zenmobile.browser.model.BrowserState
import dev.zenmobile.browser.model.Tab
import java.text.Normalizer

private val ACCENTS = Regex("\\p{M}+")

/** Small letters without accents, so that texts can be compared. */
internal fun plain(text: String) = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD).replace(ACCENTS, "")

/** What was typed, word by word, for [allIn]. */
internal fun words(typed: String): List<String> = plain(typed).split(' ').filter { it.isNotEmpty() }

/** Whether a text has every one of these [words]; capitals and accents don't matter. */
internal fun List<String>.allIn(text: String): Boolean = plain(text).let { plain -> all { it in plain } }

/**
 * Open tabs that match every typed word, in the name or the address; accents don't matter.
 * Nothing typed: the current workspace's other tabs. The tab on screen is never offered.
 */
fun BrowserState.suggestTabs(
    typed: String,
    limit: Int = 6,
): List<Tab> {
    val words = words(typed)
    val here = essentialsOf(currentSpace) + tabsOf(currentSpace)
    val everywhere = (here + essentials + spaces.flatMap(::tabsOf)).distinct()
    return (if (words.isEmpty()) here else everywhere)
        .asSequence()
        .mapNotNull(tabs::get)
        .filter { it.id != currentSpace.selected }
        .filter { tab -> words.allIn("${tab.name} ${tab.title} ${tab.url}") }
        .take(limit)
        .toList()
}
