package dev.zenmobile.browser.ui

import dev.zenmobile.browser.ui.PullGesture.Asked
import dev.zenmobile.browser.ui.PullGesture.Phase
import org.junit.Assert.assertEquals
import org.junit.Test

class PullGestureTest {
    private fun gesture(
        edge: SidebarEdge = SidebarEdge.LEFT,
        free: Boolean? = true,
    ) = PullGesture(edge, slop = 20f, holdMs = 400).apply {
        down(500f, 500f, 0)
        if (free != null) Asked.entries.forEach { answered(it, free) }
    }

    @Test
    fun `a swipe towards the page pulls the sidebar from where the finger is`() {
        val left = gesture()
        assertEquals(0f, left.move(515f, 500f, 10))
        assertEquals(Phase.UNSURE, left.phase)
        assertEquals(0f, left.move(530f, 505f, 20))
        assertEquals(Phase.SWIPED, left.phase)
        assertEquals(15f, left.move(545f, 505f, 30))
        assertEquals(Phase.PULLING, left.phase)
        // Once pulled, it goes any way.
        assertEquals(-55f, left.move(490f, 900f, 900))
        left.end()
        assertEquals(Phase.DONE, left.phase)
        assertEquals(0f, left.move(700f, 500f, 910))

        val right = gesture(SidebarEdge.RIGHT)
        right.move(470f, 500f, 20)
        right.move(440f, 500f, 30)
        assertEquals(Phase.PULLING, right.phase)
    }

    @Test
    fun `anything else is left to the page`() {
        fun after(
            x: Float,
            y: Float,
            ms: Long = 20,
        ) = gesture().apply { move(x, y, ms) }.phase
        // Scrolled down, slanting, the other way, and moved only after a hold.
        assertEquals(Phase.PAGE, after(502f, 530f))
        assertEquals(Phase.PAGE, after(530f, 525f))
        assertEquals(Phase.PAGE, after(470f, 500f))
        assertEquals(Phase.PAGE, after(505f, 500f, 450))
        assertEquals(Phase.PAGE, after(530f, 500f, 450))

        val scrolled = gesture().apply { move(500f, 540f, 20) }
        assertEquals(0f, scrolled.move(700f, 540f, 40))
        assertEquals(Phase.PAGE, scrolled.phase)
    }

    @Test
    fun `a page that scrolls sideways keeps the swipe, a slow one is waited for`() {
        fun PullGesture.swipe() =
            apply {
                move(530f, 500f, 20)
                move(545f, 500f, 30)
            }.phase
        assertEquals(Phase.PAGE, gesture(free = false).swipe())
        // It may say so only when it sees which way the finger goes, and before the first answer.
        assertEquals(Phase.PAGE, gesture().apply { answered(Asked.GECKO, false) }.swipe())
        val refused =
            gesture(free = null).apply {
                answered(Asked.GECKO, false)
                answered(Asked.GECKO, true)
                answered(Asked.PAGE, true)
            }
        assertEquals(Phase.PAGE, refused.swipe())

        val slow = gesture(free = null)
        assertEquals(0f, slow.move(560f, 500f, 20))
        // It was a swipe before the hold was over.
        assertEquals(0f, slow.move(580f, 500f, 450))
        assertEquals(Phase.SWIPED, slow.phase)
        slow.answered(Asked.GECKO, true)
        assertEquals(0f, slow.move(580f, 500f, 455))
        slow.answered(Asked.PAGE, true)
        assertEquals(10f, slow.move(590f, 500f, 460))
        assertEquals(Phase.PULLING, slow.phase)
    }

    @Test
    fun `a swipe that turns before the page answers is a scroll`() {
        val turned = gesture(free = null)
        turned.move(530f, 500f, 20)
        turned.move(540f, 560f, 30)
        Asked.entries.forEach { turned.answered(it, true) }
        assertEquals(0f, turned.move(700f, 560f, 40))
        assertEquals(Phase.PAGE, turned.phase)
    }

    @Test
    fun `a second finger is for the page`() {
        val pinch = gesture()
        pinch.end()
        assertEquals(0f, pinch.move(600f, 500f, 20))
        assertEquals(Phase.PAGE, pinch.phase)
    }
}
