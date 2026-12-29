package dev.zenmobile.browser

import dev.zenmobile.browser.search.SearchEngine
import dev.zenmobile.browser.search.SearchEngines

/** What typing in the address bar means: an address to open, or words to search for. */
object AddressInput {
    /** What was typed: opening it means loading [uri]. With an [engine] that is a search for the [words]. */
    data class Typed(
        val uri: String,
        val engine: SearchEngine? = null,
        val words: String = "",
    )

    /** With the slashes forgotten too: Gecko would understand it as well. */
    private val web = Regex("(https?):/*([^/\\s].*)", RegexOption.IGNORE_CASE)
    private val about = Regex("about:\\S+", RegexOption.IGNORE_CASE)

    /** What comes before the path, in an address without a scheme. */
    private val local = Regex("(localhost|\\d{1,3}(\\.\\d{1,3}){3}|\\[[0-9a-f.]*(:[0-9a-f.]*){2,7}])(:\\d{1,5})?", RegexOption.IGNORE_CASE)
    private val domain = Regex("(?:[\\p{L}\\p{N}_-]+\\.)+(\\p{L}[\\p{L}\\p{N}-]+)\\.?(:\\d{1,5})?")

    /** `nas:8080`, but not `16:9`. */
    private val withPort = Regex("(?=[^:]*\\p{L})[\\p{L}\\p{N}_-]+:\\d{1,5}")

    /** `name:password@host` */
    private val withPassword = Regex("[^\\s:@]+:\\S*@[^\\s@]+")
    private val otherScheme = Regex("(javascript|data|file|content|blob|jar|intent|mailto|tel|sms|view-source|resource|chrome):", RegexOption.IGNORE_CASE)
    private val lineBreak = Regex("\\s*[\\r\\n]\\s*")

    private const val MAX_HOST = 1_000

    /** As Firefox's `looksLikeUrl` for any of the words, and an address that is still being typed: `bank.` */
    private val addressLike = Regex("[/@:\\[\\\\]|\\.(?!\\s)")

    /**
     * Null when nothing was typed. Only web and `about:` addresses are opened as such; `javascript:`,
     * `file:` and the rest become a search, with the engine whose keyword comes first or the default one.
     */
    fun read(
        typed: String,
        engines: SearchEngines,
    ): Typed? {
        val text = typed.trim()
        if (text.isEmpty()) return null
        // First of all: an address must never be sent to a search engine.
        address(text)?.let { return Typed(it) }
        val words = text.replace(lineBreak, " ")
        val first = words.takeWhile { !it.isWhitespace() }
        val engine = if (first.length < words.length) engines.byKeyword(first) else null
        return if (engine != null) search(engine, words.drop(first.length).trim()) else search(engines.default, words)
    }

    private fun address(text: String): String? {
        // One copied out of a letter may be broken into lines.
        val whole = text.filterNot { it == '\r' || it == '\n' }
        web.matchEntire(whole)?.destructured?.let { (scheme, rest) -> return "$scheme://$rest" }
        if (about.matches(whole)) return whole
        val meant = isAddress(whole) && (whole.length == text.length || isAddress(text.lineSequence().first().trim()))
        // Gecko itself tries https:// first, and only a site that doesn't answer there is opened without it.
        return if (meant) "http://$whole" else null
    }

    /** For a text without a scheme. */
    private fun isAddress(text: String): Boolean {
        val host = text.takeWhile { it !in "/?#" }
        val path = text.drop(host.length)
        val hasPath = path.startsWith('/')
        if (host.length > MAX_HOST || otherScheme.matchesAt(host, 0) || (!hasPath && path.any(Char::isWhitespace))) return false
        if (local.matches(host) || withPort.matches(host) || withPassword.matches(host)) return true
        val (ending, port) = domain.matchEntire(host)?.destructured ?: return false
        // `readme.txt` alone is only words.
        return hasPath || port.isNotEmpty() || DomainEndings.exists(ending)
    }

    /** Whether there is anything in it like an address or a part of one. Such a text isn't sent anywhere until the user searches for it. */
    fun looksLikeAddress(text: String): Boolean = addressLike.containsMatchIn(text)

    /**
     * The site of an address, to show the user where they are. Only what is really the host:
     * `https://bank.lt@evil.lt/` and `https://evil.lt?bank.lt/` are evil.lt.
     */
    fun site(url: String): String {
        val address = url.substringAfter("://", "")
        if (address.isEmpty()) return url.take(100)
        return address.takeWhile { it !in "/?#\\" }.substringAfterLast('@').removePrefix("www.")
    }

    private fun search(
        engine: SearchEngine,
        words: String,
    ) = Typed(engine.search(words), engine, words)
}
