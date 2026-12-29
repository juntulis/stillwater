package dev.zenmobile.browser.model

import dev.zenmobile.browser.pages.Links
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/** A rule of Zen's Space Routing: links like [reference] open in [openIn]. */
data class Route(
    val id: String,
    /** What the address is compared with; a blank one matches nothing. */
    val reference: String = "",
    /** A workspace's id, [Routing.RECENT] or [Routing.LITTLE]. */
    val openIn: String = Routing.RECENT,
    val match: Match = Match.CONTAINS,
) {
    /** Zen's `matchType`. */
    enum class Match(val zen: String) {
        CONTAINS("contains"),
        EQUAL("equal-to"),
        REGEX("regex"),
    }

    fun matches(
        url: String,
        patterns: Patterns,
    ): Boolean =
        when {
            reference.isBlank() -> false
            match == Match.CONTAINS -> reference.lowercase() in url.lowercase()
            match == Match.EQUAL -> bare(url) == bare(reference)
            else -> patterns.matches(reference, url)
        }

    /** The address without what people leave out when they write one. */
    private fun bare(url: String): String =
        url
            .lowercase()
            .trim()
            .replace(protocol, "")
            .removePrefix("www.")
            .removeSuffix("/")

    private companion object {
        val protocol = Regex("^https?://")
    }
}

/** Where links open. Zen keeps this in the profile of each computer and doesn't sync it; so it stays on this phone. */
data class Routing(
    /** In order: the first one that matches counts. */
    val routes: List<Route> = emptyList(),
    /** Where links from other apps go that no rule is about. */
    val external: String = LITTLE,
) {
    /** What [Route.openIn] says for an address. A window without one is still to go somewhere, and is asked about then. */
    fun destination(
        url: String,
        patterns: Patterns,
        fromOutside: Boolean = false,
    ): String {
        val route = if (Links.isWeb(url)) routes.firstOrNull { it.matches(url, patterns) } else null
        return route?.openIn ?: if (fromOutside) external else RECENT
    }

    /** With a rule added at the end or changed in its place. */
    fun with(route: Route): Routing {
        val there = routes.any { it.id == route.id }
        return copy(routes = if (there) routes.map { if (it.id == route.id) route else it } else routes + route)
    }

    fun without(id: String): Routing = copy(routes = routes.filter { it.id != id })

    /** As Zen writes it, without rules that are about nothing. */
    fun toJson(): String {
        val list =
            routes.filter { it.reference.isNotBlank() }.map {
                JSONObject()
                    .put("id", it.id)
                    .put("reference", it.reference)
                    .put("openIn", it.openIn)
                    .put("matchType", it.match.zen)
            }
        return JSONObject().put("routes", JSONArray(list)).put("defaultRouteExternal", external).toString()
    }

    companion object {
        /** The workspace the user is in. */
        const val RECENT = "most-recent-space"

        /** Little Zen. Inside the browser, as in Zen, it is the same as [RECENT]. */
        const val LITTLE = "little-window"

        /** Reads [toJson]. What makes no sense is left out. */
        fun parse(json: String): Routing {
            val root = runCatching { JSONObject(json) }.getOrNull() ?: return Routing()
            val list = root.optJSONArray("routes") ?: JSONArray()
            val routes =
                (0 until list.length()).mapNotNull(list::optJSONObject).mapNotNull { route ->
                    val match = Route.Match.entries.firstOrNull { it.zen == route.opt("matchType") } ?: return@mapNotNull null
                    Route(
                        route.opt("id") as? String ?: return@mapNotNull null,
                        route.opt("reference") as? String ?: return@mapNotNull null,
                        route.opt("openIn") as? String ?: return@mapNotNull null,
                        match,
                    )
                }
            return Routing(routes.distinctBy { it.id }, root.opt("defaultRouteExternal") as? String ?: LITTLE)
        }
    }
}

/**
 * The container of a link that goes to the workspace [to]. As in Zen, the user stays who they are on
 * the page the link is from, unless they were that only because of the workspace they are in.
 */
fun BrowserState.routedContainer(
    inherited: String?,
    to: Space,
): String? = if (inherited == currentSpace.container) to.container else inherited

/**
 * The workspace [target] when an ordinary tab that goes to [url] should be there instead of its own.
 * Loading what is already in the tab again moves nothing.
 */
fun BrowserState.elsewhere(
    tabId: String,
    url: String,
    target: String,
): Space? {
    val tab = tabs[tabId] ?: return null
    val own = (positionOf(tabId)?.place as? Place.Open)?.spaceId ?: return null
    return space(target)?.takeIf { it.id != own && !Links.sameAddress(tab.url, url) }
}

/** Shows a tab in a workspace of another one: at once, or when the user comes there. */
fun BrowserState.showIn(
    tabId: String,
    spaceId: String,
    now: Boolean,
): BrowserState = if (now) selectTab(tabId) else if (spaceId == currentSpaceId) this else editSpace(spaceId) { it.copy(selected = tabId) }

/**
 * Tries the user's regular expressions. One can take ages for some addresses, and nothing can stop it
 * then: it is left alone on its own thread, and from then on matches nothing.
 */
class Patterns(private val patienceMs: Long = 300) {
    private val slow = mutableSetOf<String>()
    private var worker: ExecutorService? = null
    private var thread: Thread? = null

    fun matches(
        pattern: String,
        text: String,
    ): Boolean {
        if (pattern in slow) return false
        val worker = worker ?: newWorker().also { worker = it }
        val answer = worker.submit(Callable { Regex(pattern, RegexOption.IGNORE_CASE).containsMatchIn(text.take(LONGEST)) })
        return try {
            answer.get(patienceMs, TimeUnit.MILLISECONDS)
        } catch (_: ExecutionException) {
            // Not a regular expression, or too deep a one.
            false
        } catch (_: TimeoutException) {
            slow += pattern
            worker.shutdown()
            thread?.priority = Thread.MIN_PRIORITY
            this.worker = null
            false
        }
    }

    private fun newWorker(): ExecutorService =
        Executors.newSingleThreadExecutor { work ->
            Thread(work, "patterns").apply { isDaemon = true }.also { thread = it }
        }

    companion object {
        private const val LONGEST = 2_000

        fun isValid(pattern: String): Boolean = runCatching { Regex(pattern) }.isSuccess
    }
}
