package dev.zenmobile.browser.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SidebarEdgeTest {
    @Test
    fun `follows the finger from its own edge`() {
        assertEquals(0.25f, SidebarEdge.LEFT.pulled(0f, 100f, 400f))
        assertEquals(0.25f, SidebarEdge.RIGHT.pulled(0f, -100f, 400f))
        assertEquals(0.75f, SidebarEdge.LEFT.pulled(1f, -100f, 400f))
        assertEquals(0.75f, SidebarEdge.RIGHT.pulled(1f, 100f, 400f))
        assertEquals(0f, SidebarEdge.RIGHT.pulled(0.1f, 100f, 400f))
        assertEquals(1f, SidebarEdge.LEFT.pulled(0.9f, 100f, 400f))
    }

    @Test
    fun `a fast finger decides, a slow one leaves it where it is nearer to`() {
        assertTrue(SidebarEdge.LEFT.opens(0.1f, 900f))
        assertFalse(SidebarEdge.LEFT.opens(0.9f, -900f))
        assertTrue(SidebarEdge.RIGHT.opens(0.1f, -900f))
        assertFalse(SidebarEdge.RIGHT.opens(0.9f, 900f))
        SidebarEdge.entries.forEach { edge ->
            listOf(-300f, 0f, 300f).forEach { speed ->
                assertTrue(edge.opens(0.6f, speed))
                assertFalse(edge.opens(0.4f, speed))
                assertTrue(edge.opens(0.4f, speed, enough = 0.15f))
                assertFalse(edge.opens(0.1f, speed, enough = 0.15f))
            }
        }
    }

    @Test
    fun `hides behind its own edge`() {
        assertEquals(-400f, SidebarEdge.LEFT.shift(0f, 400f))
        assertEquals(400f, SidebarEdge.RIGHT.shift(0f, 400f))
        assertEquals(-100f, SidebarEdge.LEFT.shift(0.75f, 400f))
        SidebarEdge.entries.forEach { assertEquals(0f, it.shift(1f, 400f), 0f) }
    }
}
