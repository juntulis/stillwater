package dev.zenmobile.browser.ui

import dev.zenmobile.browser.inLithuanian
import dev.zenmobile.browser.tr
import java.text.Collator
import java.util.Locale

/** The language this app is shown in. */
private val shown: Locale
    get() = Locale.forLanguageTag(tr("en", "lt"))

/** The few whose usual Lithuanian names don't fit into a sentence, such as "norvegų bukmolas". */
private val IN_TEXT =
    mapOf(
        "nb" to "norvegų (bukmolo)",
        "nn" to "norvegų (niunorsko)",
        "zh-Hans" to "kinų (supaprastinto rašto)",
        "zh-Hant" to "kinų (tradicinio rašto)",
    )

/** For the middle of a sentence: "English"; "anglų", with "kalba" or without it. */
internal fun languageInText(tag: String): String = IN_TEXT[tag]?.takeIf { inLithuanian } ?: usualName(tag)

internal fun languageName(tag: String): String = usualName(tag).replaceFirstChar(Char::uppercase)

private fun usualName(tag: String): String = Locale.forLanguageTag(tag).getDisplayName(shown)

/** The tags with their names, by the alphabet. */
internal fun namedLanguages(tags: List<String>): List<Pair<String, String>> = tags.map { it to languageName(it) }.sortedWith(compareBy(Collator.getInstance(shown)) { it.second })
