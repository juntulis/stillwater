package dev.zenmobile.browser.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class SidebarPushTest {
    private val moved = mutableListOf<Float>()
    private val released = mutableListOf<Float>()
    private val push = push(SidebarEdge.LEFT)

    private fun push(edge: SidebarEdge) = SidebarPush(SidebarPull(edge, { moved += it }, { released += it }))

    /** A move of the finger by [by], of which the workspaces need [used]; returns what the sidebar took. */
    private fun SidebarPush.move(
        by: Float,
        used: Float = 0f,
        source: NestedScrollSource = NestedScrollSource.UserInput,
    ): Float {
        val before = onPreScroll(Offset(by, 0f), source).x
        if (before != 0f) return before
        return onPostScroll(Offset(used, 0f), Offset(by - used, 0f), source).x
    }

    private fun SidebarPush.lift(speed: Float) = runBlocking { onPreFling(Velocity(speed, 0f)).x }

    @Test
    fun `at the last workspace the sidebar goes back with the finger, both ways`() {
        assertEquals(-20f, push.move(-20f))
        assertEquals(-30f, push.move(-30f))
        assertEquals(10f, push.move(10f, used = 10f))
        assertEquals(-900f, push.lift(-900f))
        assertEquals(listOf(-20f, -30f, 10f), moved)
        assertEquals(listOf(-900f), released)
    }

    @Test
    fun `a slow finger lets go of it too`() {
        push.move(-20f)
        push.lift(0f)
        assertEquals(listOf(0f), released)
    }

    @Test
    fun `less than a pixel is not yet another workspace`() {
        assertEquals(0f, push.move(-0.4f, used = -0.4f))
        assertEquals(-20f, push.move(-20f, used = -0.3f), 0.5f)
    }

    @Test
    fun `a swipe that began between workspaces stays with them`() {
        assertEquals(0f, push.move(-20f, used = -20f))
        assertEquals(0f, push.move(-20f, used = -5f))
        assertEquals(0f, push.move(-20f))
        assertEquals(0f, push.lift(-900f))
        assertEquals(emptyList<Float>(), moved + released)
        // The next one doesn't.
        assertEquals(-20f, push.move(-20f))
    }

    @Test
    fun `the way it opens and what isn't a finger leave it where it is`() {
        assertEquals(0f, push.move(20f))
        assertEquals(0f, push.move(-20f, source = NestedScrollSource.SideEffect))
        assertEquals(0f, push.lift(900f))
        assertEquals(emptyList<Float>(), moved + released)
    }

    @Test
    fun `scrolling the tabs is none of its business`() {
        assertEquals(Offset.Zero, push.onPreScroll(Offset(0f, -20f), NestedScrollSource.UserInput))
        assertEquals(Offset.Zero, push.onPostScroll(Offset(0f, -5f), Offset(0f, -15f), NestedScrollSource.UserInput))
        assertEquals(emptyList<Float>(), moved)
    }

    @Test
    fun `at the right it goes back to the right`() {
        val right = push(SidebarEdge.RIGHT)
        assertEquals(0f, right.move(-20f))
        assertEquals(20f, right.move(20f))
        assertEquals(listOf(20f), moved)
    }
}
