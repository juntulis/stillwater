package dev.zenmobile.browser.pages

import android.icu.text.IDNA
import java.net.IDN

/** Which addresses are opened here, and how addresses are compared and named. */
internal object Links {
    enum class Target {
        /** Gecko's own business, including refusing it. */
        PAGE,

        /** Belongs to another app. */
        APP,

        /** Files of this phone: not opened at all. */
        BLOCKED,
    }

    /** Under these, as in `co.uk`, the names belong to different owners. */
    private val shared = setOf("ac", "co", "com", "edu", "gob", "gov", "ltd", "me", "mil", "ne", "net", "nom", "or", "org", "plc", "sch")

    private val gecko = setOf("http", "https", "about", "data", "blob", "javascript", "view-source", "moz-extension", "resource", "chrome")
    private val files = setOf("file", "content", "jar")

    /** How the names of sites made for phones begin. */
    private val mobile = setOf("m", "mobile")

    private const val LONGEST = 60

    private val anyCase = setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    private val withScheme = Regex("([a-z][a-z0-9+.-]*):.*", anyCase)

    /** Scheme, host, port, the rest; a name and password before the host are left out. A `\` ends the host like `/`. */
    private val web = Regex("(https?)://(?:[^/?#\\\\]*@)?(\\[[^]/?#\\\\]*]|[^:/?#\\\\]*)((?::[0-9]*)?)(.*)", anyCase)

    fun target(url: String): Target =
        when (scheme(url)) {
            null, in gecko -> Target.PAGE
            in files -> Target.BLOCKED
            else -> Target.APP
        }

    fun scheme(url: String): String? =
        withScheme
            .matchEntire(url)
            ?.groupValues
            ?.get(1)
            ?.lowercase()

    fun isWeb(url: String): Boolean = host(url) != null

    /** The host as the user knows it, with its port if there is one; null when the address has no host. */
    fun site(url: String): String? =
        web.matchEntire(url)?.destructured?.let { (_, host, port) -> if (host.isEmpty()) null else host + port }

    fun sameHost(
        a: String,
        b: String,
    ): Boolean = host(a).let { it != null && it == host(b) }

    /** Scheme, host and port, always written the same; null when the address has no host. */
    fun origin(url: String): String? =
        web.matchEntire(url)?.destructured?.let { (scheme, host, port) ->
            val usual = if (scheme.equals("https", ignoreCase = true)) ":443" else ":80"
            if (host.isEmpty()) null else "${scheme.lowercase()}://${ascii(host)}${if (port == ":" || port == usual) "" else port}"
        }

    /**
     * The part of a site's name somebody had to pay for: `example.com` for `a.b.example.com`. A guess:
     * when it is wrong, more sites than should be are taken for one. An address by number is whole.
     */
    fun owner(url: String): String? {
        val host = host(url) ?: return null
        val names = host.removeSuffix(".").split('.')
        if (host.startsWith("[") || names.last().toIntOrNull() != null) return host
        val count = if (names.size > 2 && names.last().length == 2 && names[names.size - 2] in shared) 3 else 2
        return names.takeLast(count).joinToString(".")
    }

    /** A name too long to be shown whole ends with what matters: whose it is. */
    fun shortened(site: String): String = if (site.length <= LONGEST) site else "…" + site.takeLast(LONGEST - 1)

    /** Gecko writes one address in two ways: `https://ąžuolas.lt/` for the user, `https://xn--…/` in the history. */
    fun sameAddress(
        a: String,
        b: String,
    ): Boolean = canonical(a) == canonical(b)

    /** The address without the name and password it may have. */
    fun withoutUser(url: String): String =
        web.matchEntire(url)?.destructured?.let { (scheme, host, port, rest) -> "$scheme://$host$port$rest" } ?: url

    /** The same page of the whole site, when it is on one made for phones; else null. */
    fun withoutMobile(url: String): String? {
        val (scheme, host, port, rest) = web.matchEntire(url)?.destructured ?: return null
        val names = host.split('.')
        // Only out of what comes before the owner's name: `m.lt` would be somebody's whole one.
        val before = names.size - owner(url).orEmpty().split('.').size
        val at = names.take(before.coerceAtLeast(0)).indexOfFirst { it.lowercase() in mobile }
        return if (at < 0) null else "$scheme://${(names.take(at) + names.drop(at + 1)).joinToString(".")}$port$rest"
    }

    private fun host(url: String): String? =
        web
            .matchEntire(url)
            ?.groupValues
            ?.get(2)
            ?.ifEmpty { null }
            ?.let(::ascii)

    private fun canonical(url: String): String {
        val (scheme, host, port, rest) = web.matchEntire(url)?.destructured ?: return url
        return "${scheme.lowercase()}://${ascii(host)}$port${rest.ifEmpty { "/" }}"
    }

    /** As browsers do it: `ß` is a letter of its own. Java still writes it as `ss`, which is another site. */
    private val names: IDNA? by lazy { runCatching { IDNA.getUTS46Instance(IDNA.NONTRANSITIONAL_TO_ASCII or IDNA.CHECK_BIDI) }.getOrNull() }

    private fun ascii(host: String): String {
        if (host.all { it.code < 128 }) return host.lowercase()
        val info = IDNA.Info()
        val name = names?.runCatching { nameToASCII(host, StringBuilder(), info).toString() }?.getOrNull()?.takeUnless { info.hasErrors() }
        return (name ?: runCatching { IDN.toASCII(host) }.getOrDefault(host)).lowercase()
    }
}
