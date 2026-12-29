package dev.zenmobile.browser.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import kotlin.math.abs

/** Moving the sidebar with a finger that is on something else too: [onMoved] gets pixels, [onReleased] pixels a second. */
internal class SidebarPull(
    val edge: SidebarEdge,
    val onMoved: (Float) -> Unit,
    val onReleased: (Float) -> Unit,
)

/**
 * Pushes the sidebar back with a swipe on what scrolls sideways in it: its workspaces, and their icons.
 * Those go first, so it takes a swipe that finds them at their end already.
 */
internal class SidebarPush(
    private val sidebar: SidebarPull,
) : NestedScrollConnection {
    private var pushing = false

    /** How far this swipe has scrolled them. */
    private var scrolled = 0f

    override fun onPreScroll(
        available: Offset,
        source: NestedScrollSource,
    ): Offset = if (pushing && source == NestedScrollSource.UserInput) push(available.x) else Offset.Zero

    override fun onPostScroll(
        consumed: Offset,
        available: Offset,
        source: NestedScrollSource,
    ): Offset {
        if (source != NestedScrollSource.UserInput) return Offset.Zero
        scrolled += abs(consumed.x)
        pushing = pushing || scrolled < ROUNDING && sidebar.edge.way * available.x < 0f
        return if (pushing) push(available.x) else Offset.Zero
    }

    /** The finger was lifted, however slowly it moved. */
    override suspend fun onPreFling(available: Velocity): Velocity {
        val pushed = pushing
        pushing = false
        scrolled = 0f
        if (!pushed) return Velocity.Zero
        sidebar.onReleased(available.x)
        return Velocity(available.x, 0f)
    }

    private fun push(by: Float): Offset {
        sidebar.onMoved(by)
        return Offset(by, 0f)
    }

    private companion object {
        /** Also at their end they say they have scrolled when it is by less than a pixel. */
        const val ROUNDING = 3f
    }
}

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
