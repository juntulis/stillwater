package dev.zenmobile.browser.model

import dev.zenmobile.browser.pages.Links

/**
 * A live page that isn't a tab yet: Zen's Glance, or Little Zen with a link from another app. The state
 * doesn't know about it, so it is neither saved nor sent to the computer until the user makes it a tab.
 */
data class Peek(
    /** What it would be as a tab. */
    val tab: Tab,
    /** The tab it is over, and it is seen only there; null is an empty workspace. */
    val over: String?,
    /** Whether it is Little Zen. */
    val little: Boolean = false,
    /** Closing it leads back to the app it came from. */
    val leadsBack: Boolean = false,
)

/** The one to be seen when this tab is on screen. */
fun List<Peek>.over(tabId: String?): Peek? = lastOrNull { it.over == tabId }

/** With one more from another app: the user came from that one, not from those before. */
fun List<Peek>.withLittle(
    tab: Tab,
    over: String?,
): List<Peek> = map { it.copy(leadsBack = false) } + Peek(tab, over, little = true, leadsBack = true)

fun List<Peek>.edit(
    tabId: String,
    change: (Tab) -> Tab,
): List<Peek> = map { if (it.tab.id == tabId) it.copy(tab = change(it.tab)) else it }

/** What another app opened stays in front when the tab [from] under it gives way to another one by itself. */
fun List<Peek>.following(
    from: String?,
    to: String?,
): List<Peek> = if (from == to) this else map { if (it.little && it.over == from) it.copy(over = to) else it }

/**
 * Makes a tab of a [peek] in a workspace, the current one if that is gone, and shows it: after the tab
 * [after], or beside the one it is over. The user stays who they are on the page.
 */
fun BrowserState.openPeek(
    peek: Peek,
    spaceId: String = currentSpaceId,
    after: String? = peek.over,
    beside: Boolean = false,
): BrowserState {
    val space = space(spaceId) ?: currentSpace
    val other = peek.over.takeIf { beside }
    val opened = openTab(peek.tab.copy(unsent = null), space.id, after, select = other == null, container = peek.tab.container)
    return if (other == null) opened else opened.splitWith(peek.tab.id, other)
}

/** Pinned tabs, also in folders, and Essentials: what they lead to elsewhere opens apart from them. */
fun BrowserState.staysOnSite(tabId: String): Boolean = tabId in tabs && positionOf(tabId)?.place !is Place.Open

/** Whether a link leads from a page to another site, as Zen's Glance sees it: `www.` makes another one too. */
fun leadsAway(
    from: String,
    to: String,
): Boolean = Links.isWeb(to) && (from.startsWith("about:") || !Links.sameHost(from, to))
