package dev.zenmobile.browser.ui

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.zenmobile.browser.settings.Settings.Layout

internal val TOOLBAR = 56.dp

/** What is left of a hidden toolbar above the page. */
internal val TOOLBAR_STRIP = 24.dp
private val WIDE = 600.dp
private val DOCKED_WIDTH = 288.dp
private val COLLAPSED_WIDTH = 60.dp

/** Where the toolbar with the address is. */
internal enum class ToolbarPlace {
    /** Nowhere: the address is in the sidebar. */
    NONE,
    BOTTOM,
    TOP,

    /** Above the page of a wide screen, with the buttons for it too. */
    ABOVE_PAGE,

    /** The same, but out of sight: only a strip is there, and it comes over the page. */
    HIDDEN,
}

/** What is where around the page, without what the system's bars take. */
internal data class ScreenLayout(
    /** There is room for a sidebar next to the page. */
    val wide: Boolean,
    /** How the sidebar looks; a narrow screen has only the one with the address in it. */
    val sidebar: Layout,
    /** The sidebar stands next to the page; else it slides over it. */
    val docked: Boolean,
    val sidebarWidth: Dp,
    val toolbar: ToolbarPlace,
    /** Above the page. */
    val above: Dp,
    /** Below the page. */
    val below: Dp,
    /** Next to the page, where the sidebar isn't. */
    val margin: Dp,
) {
    /** The toolbar goes over the whole screen, also above the sidebar. */
    val toolbarAcross: Boolean get() = !docked || (sidebar == Layout.COLLAPSED && toolbar == ToolbarPlace.ABOVE_PAGE)
}

/** How the user's choices fit a screen this [width]. */
internal fun screenLayout(
    width: Dp,
    chosen: Layout,
    sidebarDocked: Boolean,
    toolbarHidden: Boolean,
    toolbarOnTop: Boolean,
): ScreenLayout {
    val wide = width >= WIDE
    val sidebar = if (wide) chosen else Layout.SINGLE
    val docked = wide && sidebarDocked
    val toolbar =
        when {
            sidebar != Layout.SINGLE -> if (toolbarHidden) ToolbarPlace.HIDDEN else ToolbarPlace.ABOVE_PAGE
            docked -> ToolbarPlace.NONE
            toolbarOnTop -> ToolbarPlace.TOP
            else -> ToolbarPlace.BOTTOM
        }
    val small = toolbar == ToolbarPlace.TOP || toolbar == ToolbarPlace.BOTTOM
    return ScreenLayout(
        wide,
        sidebar,
        docked,
        sidebarWidth =
            when {
                sidebar == Layout.COLLAPSED -> COLLAPSED_WIDTH
                docked -> DOCKED_WIDTH
                else -> minOf(width * 0.86f, 340.dp)
            },
        toolbar,
        above =
            when (toolbar) {
                ToolbarPlace.NONE -> 6.dp
                ToolbarPlace.BOTTOM -> 0.dp
                ToolbarPlace.TOP, ToolbarPlace.ABOVE_PAGE -> TOOLBAR
                ToolbarPlace.HIDDEN -> TOOLBAR_STRIP
            },
        below =
            when (toolbar) {
                ToolbarPlace.BOTTOM -> TOOLBAR
                ToolbarPlace.TOP -> 4.dp
                else -> 8.dp
            },
        margin = if (small) 4.dp else 8.dp,
    )
}
