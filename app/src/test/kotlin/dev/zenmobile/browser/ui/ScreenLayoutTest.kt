package dev.zenmobile.browser.ui

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.zenmobile.browser.settings.Settings.Layout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenLayoutTest {
    private fun layout(
        width: Dp = 800.dp,
        chosen: Layout = Layout.SINGLE,
        docked: Boolean = true,
        hidden: Boolean = false,
        onTop: Boolean = false,
    ) = screenLayout(width, chosen, docked, hidden, onTop)

    @Test
    fun `a narrow screen looks the same whatever is chosen for a wide one`() {
        val expected = layout(360.dp)
        assertFalse(expected.docked)
        assertEquals(Layout.SINGLE, expected.sidebar)
        assertEquals(ToolbarPlace.BOTTOM, expected.toolbar)
        assertEquals(309.6f, expected.sidebarWidth.value, 0.01f)
        for (chosen in Layout.entries) {
            for (docked in listOf(true, false)) {
                for (hidden in listOf(true, false)) assertEquals(expected, layout(360.dp, chosen, docked, hidden))
            }
        }
        assertEquals(ToolbarPlace.TOP, layout(599.dp, Layout.COLLAPSED, onTop = true).toolbar)
    }

    @Test
    fun `with a single toolbar the address is in the sidebar while that is next to the page`() {
        val single = layout(600.dp)
        assertTrue(single.docked)
        assertEquals(ToolbarPlace.NONE, single.toolbar)
        assertEquals(288.dp, single.sidebarWidth)
        assertEquals(single, layout(600.dp, hidden = true, onTop = true))
        assertEquals(ToolbarPlace.BOTTOM, layout(docked = false).toolbar)
        assertEquals(ToolbarPlace.TOP, layout(docked = false, hidden = true, onTop = true).toolbar)
    }

    @Test
    fun `the other layouts have a toolbar above the page wherever the sidebar is`() {
        for (chosen in listOf(Layout.MULTIPLE, Layout.COLLAPSED)) {
            for (docked in listOf(true, false)) {
                val shown = layout(chosen = chosen, docked = docked, onTop = true)
                assertEquals(ToolbarPlace.ABOVE_PAGE, shown.toolbar)
                assertEquals(TOOLBAR, shown.above)
                val hidden = layout(chosen = chosen, docked = docked, hidden = true)
                assertEquals(ToolbarPlace.HIDDEN, hidden.toolbar)
                assertEquals(TOOLBAR_STRIP, hidden.above)
                // Only the room above the page changes.
                assertEquals(shown.copy(toolbar = hidden.toolbar, above = hidden.above), hidden)
            }
        }
    }

    @Test
    fun `only the collapsed sidebar has the toolbar above it too`() {
        assertFalse(layout(chosen = Layout.MULTIPLE).toolbarAcross)
        assertTrue(layout(chosen = Layout.COLLAPSED).toolbarAcross)
        assertFalse(layout(chosen = Layout.COLLAPSED, hidden = true).toolbarAcross)
        assertTrue(layout(chosen = Layout.MULTIPLE, docked = false).toolbarAcross)
    }

    @Test
    fun `the collapsed sidebar is as narrow when it slides over the page`() {
        assertEquals(60.dp, layout(chosen = Layout.COLLAPSED).sidebarWidth)
        assertEquals(60.dp, layout(chosen = Layout.COLLAPSED, docked = false).sidebarWidth)
        assertEquals(340.dp, layout(chosen = Layout.MULTIPLE, docked = false).sidebarWidth)
    }
}
