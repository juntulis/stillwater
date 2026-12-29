package dev.zenmobile.browser

import java.util.Locale

/** Android sets it to the language chosen for this app, or to the phone's. */
internal val inLithuanian: Boolean
    get() = Locale.getDefault().language == "lt"

/**
 * What the interface says, in the user's language. Both texts stand where they are shown, because there
 * are only two languages. The answer changes with the language, so it isn't for keeping in a `val`.
 */
internal fun tr(
    english: String,
    lithuanian: String,
): String = if (inLithuanian) lithuanian else english

internal fun percent(count: Int): String = tr("$count%", "$count %")
