package dev.zenmobile.browser.pages

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import dev.zenmobile.browser.MainActivity

/** A link for another app: `intent:`, `market:`, `tel:`, `mailto:` and the like. */
internal class ExternalLink private constructor(
    private val intent: Intent,
    /** The page to show when no app can open the link. */
    val fallback: String?,
) {
    /** False when no app could be started. */
    fun open(context: Context): Boolean =
        try {
            context.startActivity(intent)
            true
        } catch (_: RuntimeException) {
            // No such app, not allowed, too long: a site wrote this intent, so anything can be wrong with it.
            false
        }

    companion object {
        /** Null when the link isn't one that may be handed over. */
        fun parse(url: String): ExternalLink? {
            val isIntent = Links.scheme(url) == "intent"
            val intent =
                runCatching { if (isIntent) Intent.parseUri(url, Intent.URI_INTENT_SCHEME) else Intent(Intent.ACTION_VIEW, url.toUri().normalizeScheme()) }
                    .getOrNull() ?: return null
            if (!mayCarry(intent.dataString)) return null
            val fallback = if (isIntent) intent.getStringExtra("browser_fallback_url")?.takeIf(Links::isWeb) else null
            // A site may only ask for screens that are open to browsers, never name one or grant anything.
            intent.component = null
            intent.selector = null
            intent.clipData = null
            intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK
            intent.addCategory(Intent.CATEGORY_BROWSABLE)
            return ExternalLink(intent, fallback)
        }

        fun mayCarry(data: String?): Boolean = data == null || Links.scheme(data).let { it != null && it !in never }

        private val never = setOf("file", "content", "jar", "javascript", "data", "blob", "about", "resource", "chrome", "intent")
    }
}

/** Opens the system's share screen, without this app in it. False when there is none. */
internal fun share(
    context: Context,
    text: String,
    title: String? = null,
): Boolean =
    try {
        val intent = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text).putExtra(Intent.EXTRA_SUBJECT, title)
        val others = Intent.createChooser(intent, null).putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(ComponentName(context, MainActivity::class.java)))
        context.startActivity(others.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (_: RuntimeException) {
        // The text comes from a page and may be too long for Android.
        false
    }
