package dev.zenmobile.browser.pages

import android.content.Context
import androidx.annotation.StringRes
import dev.zenmobile.browser.R
import dev.zenmobile.browser.tr
import org.mozilla.geckoview.WebRequestError
import java.security.MessageDigest
import java.util.Base64

/** The page shown instead of one that couldn't be loaded. */
internal object ErrorPage {
    private const val PREFIX = "data:text/html;charset=utf-8;base64,"
    private const val MAX_SHOWN = 300

    /** Only on an error page may a page ask for this; Gecko remembers it for the site until the app is closed. */
    private const val ALLOW_HTTP = "document.querySelector('button').onclick = () => document.reloadWithHttpsOnlyException()"

    enum class Reason(
        @StringRes val title: Int,
        @StringRes val text: Int,
    ) {
        OFFLINE(R.string.pages_error_offline, R.string.pages_error_offline_text),
        NOT_FOUND(R.string.pages_error_not_found, R.string.pages_error_not_found_text),
        TIMEOUT(R.string.pages_error_timeout, R.string.pages_error_timeout_text),
        REFUSED(R.string.pages_error_refused, R.string.pages_error_refused_text),
        INSECURE(R.string.pages_error_insecure, R.string.pages_error_insecure_text),
        HTTPS_ONLY(R.string.pages_error_https_only, R.string.pages_error_https_only_text),
        LOCAL_NETWORK(R.string.pages_error_local_network, R.string.pages_error_local_network_text),
        DANGEROUS(R.string.pages_error_dangerous, R.string.pages_error_dangerous_text),
        OTHER(R.string.pages_error_other, R.string.pages_error_other_text),
    }

    fun reason(
        code: Int,
        category: Int,
    ): Reason =
        when (code) {
            WebRequestError.ERROR_OFFLINE -> Reason.OFFLINE
            WebRequestError.ERROR_UNKNOWN_HOST, WebRequestError.ERROR_UNKNOWN_PROXY_HOST -> Reason.NOT_FOUND
            WebRequestError.ERROR_NET_TIMEOUT -> Reason.TIMEOUT
            WebRequestError.ERROR_CONNECTION_REFUSED,
            WebRequestError.ERROR_PROXY_CONNECTION_REFUSED,
            WebRequestError.ERROR_NET_RESET,
            WebRequestError.ERROR_NET_INTERRUPT,
            -> Reason.REFUSED
            WebRequestError.ERROR_SECURITY_BAD_CERT,
            WebRequestError.ERROR_SECURITY_SSL,
            WebRequestError.ERROR_BAD_HSTS_CERT,
            -> Reason.INSECURE
            WebRequestError.ERROR_HTTPS_ONLY -> Reason.HTTPS_ONLY
            WebRequestError.ERROR_LOCAL_NETWORK_ACCESS_DENIED -> Reason.LOCAL_NETWORK
            else -> if (category == WebRequestError.ERROR_CATEGORY_SAFEBROWSING) Reason.DANGEROUS else Reason.OTHER
        }

    fun uri(
        context: Context,
        url: String,
        error: WebRequestError,
    ): String {
        val reason = reason(error.code, error.category)
        val html =
            html(
                title = context.getString(reason.title),
                text = context.getString(reason.text, error.code),
                url = url,
                retry = context.getString(R.string.pages_error_retry).takeIf { reason != Reason.DANGEROUS && Links.isWeb(url) },
                allowHttp = context.getString(R.string.pages_error_https_only_open).takeIf { reason == Reason.HTTPS_ONLY },
            )
        return PREFIX + Base64.getEncoder().encodeToString(html.toByteArray())
    }

    /** Whether the address is an error page. Gecko doesn't let sites open `data:` addresses in a tab. */
    fun matches(url: String): Boolean = url.startsWith(PREFIX)

    /**
     * [retry] is the label of the link that tries again, [allowHttp] of the button that opens the page
     * though its connection isn't secure; null: no such link or button.
     */
    fun html(
        title: String,
        text: String,
        url: String,
        retry: String?,
        allowHttp: String? = null,
    ): String {
        val link = retry?.let { "<a href=\"${escape(url)}\">${escape(it)}</a>" }.orEmpty()
        val button = allowHttp?.let { "<button>${escape(it)}</button><script>$ALLOW_HTTP</script>" }.orEmpty()
        // No other script may run, whatever gets into the page.
        val scripts = if (allowHttp == null) "" else "; script-src 'sha256-${sha256(ALLOW_HTTP)}'"
        return """
            <!doctype html>
            <html lang="${tr("en", "lt")}">
            <head>
            <meta charset="utf-8">
            <meta http-equiv="Content-Security-Policy" content="default-src 'none'; style-src 'unsafe-inline'$scripts">
            <meta name="viewport" content="width=device-width">
            <meta name="color-scheme" content="light dark">
            <title>${escape(title)}</title>
            <style>
            body { margin: 0; min-height: 100vh; display: flex; align-items: center; justify-content: center;
              font: 16px/1.5 sans-serif; background: #f2f0e3; color: #2e2e2e; }
            main { max-width: 28rem; padding: 2rem; }
            h1 { font-size: 1.5rem; line-height: 1.25; margin: 0 0 .75rem; }
            p { margin: 0 0 1rem; }
            .url { opacity: .65; overflow-wrap: anywhere; font-size: .875rem; }
            a, button { display: inline-block; margin: .5rem .5rem 0 0; padding: .75rem 1.25rem; border-radius: .75rem;
              background: #f76f53; color: #1c1b1a; font: inherit; font-weight: 600; text-decoration: none; }
            button { border: 0; background: #8883; color: inherit; }
            @media (prefers-color-scheme: dark) { body { background: #1c1b1a; color: #d1cfc0; } }
            </style>
            </head>
            <body><main><h1>${escape(title)}</h1><p>${escape(text)}</p><p class="url">${escape(url.take(MAX_SHOWN))}</p>$link$button</main></body>
            </html>
            """.trimIndent()
    }

    private fun sha256(text: String): String = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256").digest(text.toByteArray()))

    private fun escape(text: String): String =
        text
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&#39;")
}
