package dev.zenmobile.browser.ui

/** The edge of the screen the sidebar is at, and slides out from. How much of it is in view is told as 0–1. */
internal enum class SidebarEdge(
    /** Which way it goes when it opens. */
    val way: Int,
) {
    LEFT(1),
    RIGHT(-1),
    ;

    /** What is in view after a finger moved it by [delta] pixels. */
    fun pulled(
        seen: Float,
        delta: Float,
        width: Float,
    ): Float = (seen + way * delta / width).coerceIn(0f, 1f)

    /** Whether it goes on to open when let go with a [speed] in pixels a second; for a slow one [enough] of it has to be in view. */
    fun opens(
        seen: Float,
        speed: Float,
        enough: Float = 0.5f,
    ): Boolean = if (speed in -FLING..FLING) seen > enough else way * speed > 0

    /** How far from its place it is drawn. */
    fun shift(
        seen: Float,
        width: Float,
    ): Float = way * (seen - 1f) * width

    private companion object {
        const val FLING = 600f
    }
}
