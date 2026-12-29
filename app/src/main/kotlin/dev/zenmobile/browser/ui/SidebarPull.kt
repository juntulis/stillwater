package dev.zenmobile.browser.ui

import kotlin.math.abs

/** Pulling the sidebar out from anywhere on a page: [onMoved] gets pixels, [onReleased] pixels a second. */
internal class SidebarPull(
    val edge: SidebarEdge,
    val onMoved: (Float) -> Unit,
    val onReleased: (Float) -> Unit,
)

/**
 * Tells a quick swipe that pulls the sidebar out from all else a finger does on a page. It is one
 * finger that moves at once, straight towards where the sidebar opens, on a page that has no use for it.
 */
internal class PullGesture(
    private val edge: SidebarEdge,
    private val slop: Float,
    private val holdMs: Long,
) {
    enum class Phase {
        /** It may still become either; the page gets the touches. */
        UNSURE,

        /** It is such a swipe, but the page, which still gets it, may keep it. */
        SWIPED,

        /** It is something for the page. */
        PAGE,

        /** The sidebar follows the finger. */
        PULLING,

        /** The sidebar was let go of, the rest is nobody's. */
        DONE,
    }

    /** Who knows whether the page has a use for the swipe. */
    enum class Asked {
        /** About the page as a whole, and about what handles touches by itself. */
        GECKO,

        /** About what scrolls inside the page. */
        PAGE,
    }

    var phase = Phase.UNSURE
        private set
    private val agreed = mutableSetOf<Asked>()
    private var refused = false

    /** Whether the page leaves such a swipe to others. It takes a while until all have answered. */
    val free: Boolean?
        get() =
            when {
                refused -> false
                agreed.size == Asked.entries.size -> true
                else -> null
            }
    private var startX = 0f
    private var startY = 0f
    private var startMs = 0L
    private var x = 0f

    /** How far the finger has come. */
    val along: Float get() = x - startX

    fun down(
        x: Float,
        y: Float,
        ms: Long,
    ) {
        startX = x
        startY = y
        startMs = ms
        this.x = x
    }

    /** One may be asked more than once, and one refusal is enough. */
    fun answered(
        by: Asked,
        free: Boolean,
    ) {
        if (free) agreed += by else refused = true
    }

    /** How far the sidebar is pulled by this move. */
    fun move(
        x: Float,
        y: Float,
        ms: Long,
    ): Float {
        if (phase == Phase.UNSURE || phase == Phase.SWIPED) decide(edge.way * (x - startX), abs(y - startY), ms)
        val moved = if (phase == Phase.PULLING) x - this.x else 0f
        this.x = x
        return moved
    }

    private fun decide(
        along: Float,
        across: Float,
        ms: Long,
    ) {
        val swipes = along > slop && along > STRAIGHT * across
        phase =
            when {
                phase == Phase.SWIPED && swipes && free == null -> Phase.SWIPED
                phase == Phase.SWIPED -> if (swipes && free == true) Phase.PULLING else Phase.PAGE
                // Text is selected or something dragged after a hold.
                ms - startMs > holdMs -> Phase.PAGE
                swipes -> Phase.SWIPED
                across > slop || along < -slop -> Phase.PAGE
                else -> Phase.UNSURE
            }
    }

    /** The finger was lifted, or another one was put down. */
    fun end() {
        phase = if (phase == Phase.PULLING || phase == Phase.DONE) Phase.DONE else Phase.PAGE
    }

    private companion object {
        const val STRAIGHT = 2f
    }
}
