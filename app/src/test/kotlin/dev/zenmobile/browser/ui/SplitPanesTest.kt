package dev.zenmobile.browser.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.zenmobile.browser.model.Grid
import dev.zenmobile.browser.model.Pane
import dev.zenmobile.browser.model.Side
import dev.zenmobile.browser.model.Split
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SplitPanesTest {
    private val space = IntSize(400, 800)

    private fun split(
        vararg tabs: String,
        grid: Grid = Grid.GRID,
    ) = Split.of("S", tabs.toList(), grid)

    /** `(1 2)` is next to each other, `[1 2]` one under another. */
    private fun Pane.text(): String =
        when (this) {
            is Pane.Leaf -> tabId
            is Pane.Line -> panes.joinToString(" ", if (across) "(" else "[", if (across) ")" else "]") { it.text() }
        }

    private val Split.text: String get() = layout.text()

    /** A phone held upright, and an unfolded one. */
    private fun narrow(split: Split?) = PaneLayout(split, 380.dp, 820.dp)

    private fun wide(split: Split?) = PaneLayout(split, 800.dp, 900.dp)

    private fun PaneLayout.carried(
        tabId: String,
        x: Int,
        y: Int,
    ) = carried(tabId, Offset(x.toFloat(), y.toFloat()), split!!.places(space, 8))

    @Test
    fun `an upright phone shows panes one under another`() {
        val row = split("1", "2")
        assertEquals("[1 2]", shownAs(row, 380.dp, 820.dp).text)
        assertEquals("[(1 2) 3]", shownAs(split("1", "2", "3"), 380.dp, 820.dp).text)
        val column = split("1", "2", grid = Grid.COLUMN)
        assertSame(column, shownAs(column, 380.dp, 820.dp))
        assertSame(row, shownAs(row, 600.dp, 820.dp))
        assertSame(column, shownAs(column, 600.dp, 820.dp))
    }

    @Test
    fun `a phone lying on its side shows panes next to each other`() {
        val column = split("1", "2", "3", grid = Grid.COLUMN)
        assertEquals("(1 2 3)", shownAs(column, 820.dp, 380.dp).text)
        assertSame(column, shownAs(column, 820.dp, 500.dp))
        val row = split("1", "2", "3")
        assertSame(row, shownAs(row, 820.dp, 380.dp))
        // Small both ways: the longer side decides.
        assertEquals("[1 2]", shownAs(split("1", "2"), 380.dp, 450.dp).text)
        assertEquals("[1 2]", shownAs(split("1", "2", grid = Grid.COLUMN), 380.dp, 450.dp).text)
    }

    @Test
    fun `gaps are only between panes`() {
        assertEquals(mapOf("1" to IntRect(0, 0, 196, 800), "2" to IntRect(204, 0, 400, 800)), split("1", "2").places(space, 8))
        assertEquals(
            mapOf("1" to IntRect(0, 0, 196, 396), "2" to IntRect(0, 404, 196, 800), "3" to IntRect(204, 0, 400, 800)),
            split("1", "2", "3").places(space, 8),
        )
        // An odd gap is as thick as an even one.
        val odd = split("1", "2", "3", grid = Grid.COLUMN).places(IntSize(401, 801), 21)
        assertEquals(listOf(21, 21), listOf(odd.getValue("2").top - odd.getValue("1").bottom, odd.getValue("3").top - odd.getValue("2").bottom))
        assertEquals(801, odd.getValue("3").bottom)
    }

    @Test
    fun `panes are never less than nothing`() {
        val places = split("1", "2", "3", "4", grid = Grid.COLUMN).places(IntSize(400, 20), 24)
        assertTrue(places.values.all { it.width >= 0 && it.height >= 0 })
    }

    @Test
    fun `a border is in the middle of its gap`() {
        val (across, below) = split("1", "2", "3").gaps().sortedBy { !it.across }
        assertEquals(IntRect(188, 0, 212, 800), across.place(space, 24))
        assertEquals(IntRect(0, 388, 200, 412), below.place(space, 24))
    }

    @Test
    fun `a page that stays keeps its view`() {
        assertEquals(listOf("1"), views(emptyList(), listOf("1")))
        assertEquals(listOf("2"), views(listOf("1"), listOf("2")))
        assertEquals(listOf("1", "2"), views(listOf("1"), listOf("2", "1")))
        assertEquals(listOf(null, "2"), views(listOf("1", "2"), listOf("2")))
        assertEquals(listOf("1", "2"), views(listOf(null, "2"), listOf("1", "2")))
        assertEquals(listOf("1"), views(listOf("1", "2"), listOf("1")))
        assertEquals(listOf("4", "2", "3"), views(listOf("1", "2"), listOf("4", "2", "3")))
    }

    @Test
    fun `sides are translated for a split that is shown turned`() {
        val turned = narrow(split("1", "2"))
        assertTrue(turned.turned)
        assertEquals(listOf(Side.LEFT, Side.RIGHT), listOf(Side.TOP, Side.BOTTOM).map(turned::inState))
        val same = wide(split("1", "2"))
        assertFalse(same.turned)
        assertEquals(Side.entries, Side.entries.map(same::inState))
        assertFalse(narrow(null).turned)
    }

    @Test
    fun `the mark is where the tab will be`() {
        assertEquals(listOf(Side.TOP, Side.TOP, Side.BOTTOM, Side.BOTTOM), Side.entries.map(narrow(null)::fitting))
        assertEquals(listOf(Side.LEFT, Side.LEFT, Side.RIGHT, Side.RIGHT), Side.entries.map(PaneLayout(null, 820.dp, 380.dp)::fitting))
        assertEquals(Side.entries, Side.entries.map(wide(null)::fitting))
        // It is so for every split and side.
        for (layout in listOf(split("1", "2"), split("1", "2", "3"), split("1", "2", grid = Grid.COLUMN))) {
            for (side in Side.entries) {
                val shown = narrow(layout)
                val area = shownAs(layout.adding("9", side = shown.inState(side)), 380.dp, 820.dp).areas().getValue("9")
                assertEquals(shown.fitting(side), if (area.top == 0f) Side.TOP else Side.BOTTOM)
                assertEquals(1f, area.width)
            }
        }
        val whole = Rect(0f, 0f, 400f, 800f)
        assertEquals(Rect(200f, 0f, 400f, 800f), whole.half(Side.RIGHT))
        assertEquals(Rect(0f, 0f, 400f, 400f), whole.half(Side.TOP))
        assertEquals(whole, whole.half(null))
    }

    @Test
    fun `a carried pane goes where it is seen to go`() {
        val layout = wide(split("1", "2"))
        // Over the right pane: its top, its middle, and its right edge.
        assertEquals("[1 2]", layout.carried("1", 300, 20).after?.text)
        assertEquals(Side.TOP, layout.carried("1", 300, 20).half)
        assertEquals("(2 1)", layout.carried("1", 300, 400).after?.text)
        assertNull(layout.carried("1", 300, 400).half)
        assertEquals(Side.RIGHT, layout.carried("1", 390, 400).half)
        // Left of it is where it is now; over itself and over the gap is nowhere.
        for (x in listOf(206, 100, 200)) assertEquals(Moving("1"), layout.carried("1", x, 400))
    }

    @Test
    fun `two carried on a narrow screen stay next to each other on the computer`() {
        val layout = narrow(split("1", "2"))
        // The lower pane, at the left, right and bottom edges.
        assertEquals(Moving("1"), layout.carried("1", 5, 600))
        for ((x, y) in listOf(395 to 600, 200 to 790)) {
            val moving = layout.carried("1", x, y)
            assertEquals("(2 1)", moving.after?.text)
            assertEquals(Side.BOTTOM, moving.half)
        }
    }

    @Test
    fun `sides are right when the whole split turns`() {
        // Seen as [1 2 3]: 1 beside 3.
        val column = narrow(split("1", "2", "3", grid = Grid.ROW))
        val beside = column.carried("1", 5, 700)
        assertEquals("(2 [1 3])", beside.after?.text)
        assertEquals(Side.LEFT, beside.half)
        // Seen as [(1 2) 3]. Without 3 the other two are the outermost line, and that can only go down.
        val grid = narrow(split("1", "2", "3"))
        val before = grid.carried("3", 5, 200)
        assertEquals("[3 1 2]", shownAs(before.after!!, 380.dp, 820.dp).text)
        assertEquals(Side.TOP, before.half)
    }

    @Test
    fun `the toggle is there only when it is seen`() {
        assertEquals("[1 2]", wide(split("1", "2")).toggled()?.text)
        assertEquals("(1 2)", wide(split("1", "2", grid = Grid.COLUMN)).toggled()?.text)
        assertEquals("[1 2 3]", narrow(split("1", "2", "3")).toggled()?.text)
        assertNull(narrow(split("1", "2")).toggled())
        assertNull(narrow(split("1", "2", "3", grid = Grid.COLUMN)).toggled())
        // Even sizes alone are no other direction.
        assertNull(narrow(split("1", "2").let { it.resizing(it.gaps()[0], 10f) }).toggled())
        assertNull(wide(null).toggled())
    }

    @Test
    fun `holes follow the border and pages wait`() {
        val area = Rect(10f, 20f, 410f, 820f)
        assertEquals(listOf(Hole(area, area)), wide(null).holes(area, 8))
        val layout = wide(split("1", "2"))
        layout.seen = layout.split!!.let { it.resizing(it.gaps()[0], 10f) }
        assertEquals(listOf(Rect(10f, 20f, 246f, 820f), Rect(254f, 20f, 410f, 820f)), layout.holes(area, 8).map { it.seen })
        assertEquals(listOf(Rect(10f, 20f, 206f, 820f), Rect(214f, 20f, 410f, 820f)), layout.holes(area, 8).map { it.page })
    }

    @Test
    fun `a border dragged in a turned split is the same one in the state`() {
        val state = split("1", "2", "3")
        val shown = shownAs(state, 380.dp, 820.dp)
        for (gap in shown.gaps()) assertEquals(shown.resizing(gap, 12f), state.resizing(gap, 12f).turned())
    }

    @Test
    fun `sides have names`() {
        assertEquals(listOf("kairėje", "viršuje", "dešinėje", "apačioje"), Side.entries.map { it.place })
        assertEquals(listOf("kairėn", "aukštyn", "dešinėn", "žemyn"), Side.entries.map { it.way })
    }
}
