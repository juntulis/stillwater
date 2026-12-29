package dev.zenmobile.browser.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SplitTest {
    // The layout

    private fun split(
        vararg tabs: String,
        grid: Grid = Grid.GRID,
    ) = Split.of("S", tabs.toList(), grid)

    /** `(1 2)` is next to each other, `[1 2]` one under another; sizes other than even ones follow a colon. */
    private fun Pane.text(even: Float = 100f): String {
        val size = if (kotlin.math.abs(size - even) < 0.1f) "" else ":${Math.round(size)}"
        return when (this) {
            is Pane.Leaf -> tabId + size
            is Pane.Line -> panes.joinToString(" ", if (across) "(" else "[", if (across) ")" else "]") { it.text(100f / panes.size) } + size
        }
    }

    private val Split.text: String get() = layout.text()

    @Test
    fun `tabs are laid out as in Zen`() {
        assertEquals("(1 2)", split("1", "2").text)
        assertEquals("([1 2] 3)", split("1", "2", "3").text)
        assertEquals("([1 2] [3 4])", split("1", "2", "3", "4").text)
        assertEquals("(1 2 3)", split("1", "2", "3", grid = Grid.ROW).text)
        assertEquals("[1 2 3]", split("1", "2", "3", grid = Grid.COLUMN).text)
        assertEquals("[1 2 3]", split("1", "2", "3").laidOut(Grid.COLUMN).text)
        assertEquals(Grid.COLUMN, split("1", "2", "3").laidOut(Grid.COLUMN).grid)
        assertEquals(listOf(Grid.GRID, Grid.ROW, Grid.COLUMN, Grid.GRID, Grid.GRID), listOf("grid", "vsep", "hsep", "new", null).map(Grid::of))
    }

    @Test
    fun `the rest takes the room of a tab that left`() {
        assertEquals("(1 3)", split("1", "2", "3", grid = Grid.ROW).keeping { it != "2" }?.text)
        assertEquals("(1 3)", split("1", "2", "3").keeping { it != "2" }?.text)
        // The column left alone joins the line it was laid across.
        assertEquals("[1 2]", split("1", "2", "3").keeping { it != "3" }?.text)
        assertNull(split("1", "2").keeping { it != "2" })
        assertNull(split("1", "2").keeping { false })
        val same = split("1", "2")
        assertSame(same, same.keeping { true })
    }

    @Test
    fun `sizes stay in proportion when a tab leaves`() {
        val row = split("1", "2", "3", "4", grid = Grid.ROW).let { it.resizing(it.gaps().first(), 10f) }
        assertEquals("(1:35 2:15 3 4)", row.text)
        assertEquals("(1:47 2:20 4)", row.keeping { it != "3" }?.text)
    }

    @Test
    fun `a new tab goes to the end or beside another one`() {
        assertEquals("(1 2 3)", split("1", "2").adding("3").text)
        assertEquals("(1:25 3:25 2:50)", split("1", "2").adding("3", "1", Side.RIGHT).text)
        assertEquals("(3:25 1:25 2:50)", split("1", "2").adding("3", "1", Side.LEFT).text)
        assertEquals("(1 [2 3])", split("1", "2").adding("3", "2", Side.BOTTOM).text)
        assertEquals("([3 1] 2)", split("1", "2").adding("3", "1", Side.TOP).text)
        // Beside everything.
        assertEquals("(3 1 2)", split("1", "2").adding("3", side = Side.LEFT).text)
        assertEquals("(1 2 3)", split("1", "2").adding("3", side = Side.RIGHT).text)
        assertEquals("[3 (1 2)]", split("1", "2").adding("3", side = Side.TOP).text)
        assertEquals("[(1 2) 3]", split("1", "2").adding("3", side = Side.BOTTOM).text)
    }

    @Test
    fun `a dragged tab changes places or goes to a side`() {
        val row = split("1", "2", "3", grid = Grid.ROW)
        assertEquals("(2 3 1)", row.moving("1", "3", null).text)
        assertEquals("(3 1 2)", row.moving("3", "1", null).text)
        assertEquals("(2 1 3)", row.moving("1", "3", Side.LEFT).text)
        assertEquals("(2 3 1)", row.moving("1", "3", Side.RIGHT).text)
        assertEquals("(1 3 2)", row.moving("3", "1", Side.RIGHT).text)
        assertEquals("(2 [3 1])", row.moving("1", "3", Side.BOTTOM).text)
        assertEquals("[2 1]", split("1", "2").moving("1", "2", Side.BOTTOM).text)
        val grid = split("1", "2", "3")
        assertEquals("([3 2] 1)", grid.moving("1", "3", null).text)
        assertEquals("(2:50 1:25 3:25)", grid.moving("1", "3", Side.LEFT).text)
        assertSame(grid, grid.moving("1", "1", Side.LEFT))
        assertSame(grid, grid.moving("1", "missing", null))
    }

    @Test
    fun `places are changed only within a line`() {
        val grid = split("1", "2", "3")
        assertEquals("([2 1] 3)", grid.shifting("1", 1).text)
        assertSame(grid, grid.shifting("1", -1))
        assertSame(grid, grid.shifting("3", 1))
        assertEquals("(3 [1 2])", grid.shifting("3", -1).text)
        val uneven = split("1", "2").let { it.resizing(it.gaps().single(), 20f) }
        assertEquals("(2:70 1:30)", uneven.shifting("1", 1).text)
    }

    @Test
    fun `a border moves what is on both sides and pushes further ones`() {
        val row = split("1", "2", "3", "4", grid = Grid.ROW)
        val (first, _, last) = row.gaps()
        assertEquals("(1:30 2:20 3 4)", row.resizing(first, 5f).text)
        // Two of 25 can give 10 each.
        assertEquals("(1:45 2:15 3:15 4)", row.resizing(first, 20f).text)
        assertEquals("(1:55 2:15 3:15 4:15)", row.resizing(first, 80f).text)
        assertEquals("(1 2:15 3:15 4:45)", row.resizing(last, -20f).text)
        val grid = split("1", "2", "3", "4")
        val inner = grid.gaps().last()
        assertEquals(listOf(1), inner.path)
        assertEquals("([1 2] [3:60 4:40])", grid.resizing(inner, 10f).text)
        assertEquals(grid, grid.resizing(inner.copy(path = listOf(7)), 10f))
        assertEquals(grid, grid.resizing(inner.copy(index = 1), 10f))
    }

    @Test
    fun `panes and borders cover the space`() {
        val grid = split("1", "2", "3")
        assertEquals(
            mapOf("1" to Area(0f, 0f, .5f, .5f), "2" to Area(0f, .5f, .5f, 1f), "3" to Area(.5f, 0f, 1f, 1f)),
            grid.areas(),
        )
        assertEquals(
            listOf(Gap(listOf(0), 0, false, Area(0f, .5f, .5f, .5f), 1f), Gap(emptyList(), 0, true, Area(.5f, 0f, .5f, 1f), 1f)),
            grid.gaps(),
        )
        assertEquals("[(1 2) 3]", grid.turned().text)
        assertEquals(Area(0f, .5f, 1f, 1f), grid.turned().areas()["3"])
        assertEquals(grid, grid.turned().turned())
        assertEquals(listOf(Side.TOP, Side.LEFT, Side.BOTTOM, Side.RIGHT), Side.entries.map { it.turned() })
    }

    @Test
    fun `a quarter from an edge is its side`() {
        assertEquals(Side.LEFT, Side.at(.1f, .5f))
        assertEquals(Side.TOP, Side.at(.2f, .1f))
        assertEquals(Side.RIGHT, Side.at(.8f, .5f))
        assertEquals(Side.BOTTOM, Side.at(.5f, .99f))
        assertNull(Side.at(.5f, .5f))
        assertNull(Side.at(.26f, .7f))
    }

    // In a state

    private fun tab(id: String) = Tab(id, "https://$id.lt")

    /** Workspace A has 1–5 open, P and Q pinned, and Essentials E and F. */
    private val start =
        listOf("5", "4", "3", "2", "1", "Q", "P", "F", "E")
            .fold(BrowserState(listOf(Space("A", "A"), Space("B", "B")), "A")) { state, id -> state.openTab(tab(id)) }
            .move("P", Place.Pinned("A"))
            .move("Q", Place.Pinned("A"))
            .move("E", Place.Essentials)
            .move("F", Place.Essentials)
            .selectTab("1")

    private val BrowserState.open: List<String> get() = space("A")!!.tabs
    private val BrowserState.split: Split get() = splits.values.single()

    @Test
    fun `split tabs stand together and are shown together`() {
        val state = start.splitWith("4", "2")
        assertEquals(listOf("1", "2", "4", "3", "5"), state.open)
        assertEquals("4", state.selectedTab?.id)
        assertEquals(listOf("2", "4"), state.onScreen)
        assertEquals(listOf("1"), state.selectTab("1").onScreen)
        assertEquals(state.split, state.splitOf("2"))
        assertNull(state.splitOf("1"))
        assertNull(state.splitOf(null))
        assertTrue(state.split.id in state.ids)
        assertTrue(state.selectSpace("B").onScreen.isEmpty())
    }

    @Test
    fun `the side says how a split begins and where one more tab goes`() {
        assertEquals("(4 2)", start.splitWith("4", "2", Side.LEFT).split.text)
        assertEquals("(2 4)", start.splitWith("4", "2", Side.RIGHT).split.text)
        assertEquals("[4 2]", start.splitWith("4", "2", Side.TOP).split.text)
        val column = start.splitWith("4", "2", Side.BOTTOM)
        assertEquals("[2 4]", column.split.text)
        assertEquals(Grid.COLUMN, column.split.grid)
        val three = column.splitWith("1", "2", Side.LEFT)
        assertEquals("[(1 2) 4]", three.split.text)
        assertEquals(column.split.id, three.split.id)
        assertEquals(listOf("1", "2", "4", "3", "5"), three.open)
        assertEquals("(1 [2 4])", column.splitWith("1", "2", Side.LEFT, whole = true).split.text)
    }

    @Test
    fun `there is room for four`() {
        val four = start.splitWith("2", "1").splitWith("3", "1").splitWith("4", "1")
        assertEquals(listOf("1", "2", "3", "4"), four.split.tabs)
        assertFalse(four.canSplit("5", "1"))
        assertSame(four, four.splitWith("5", "1"))
        assertFalse(four.canSplit("2", "1"))
        assertFalse(start.canSplit("1", "1"))
        assertFalse(start.canSplit("missing", "1"))
        assertFalse(start.canSplit("1", "missing"))
        // A tab of another split leaves it.
        val two = start.splitWith("2", "1").splitWith("4", "3")
        val moved = two.splitWith("2", "3")
        assertEquals(listOf("3", "4", "2"), moved.split.tabs)
        assertEquals(listOf("1", "3", "4", "2", "5"), moved.open)
    }

    @Test
    fun `copies of pinned tabs and Essentials are split with ordinary ones`() {
        for (id in listOf("P", "E")) {
            val state = start.editTab(id) { it.copy(unsent = "https://x.lt") }.splitWith(id, "2")
            val copy = state.split.tabs.last()
            assertEquals("2", state.split.tabs.first())
            assertNotEquals(id, copy)
            assertEquals(start.tabs.getValue(id).copy(id = copy, homeUrl = null), state.tabs[copy])
            assertEquals(start.positionOf(id), state.positionOf(id))
            assertEquals(copy, state.selectedTab?.id)
            // The other way round it is the same.
            val back = start.splitWith("2", id).split.tabs
            assertEquals("2", back.last())
            assertNotEquals(id, back.first())
        }
        val both = start.splitWith("E", "P")
        assertTrue(both.split.tabs.none { it == "E" || it == "P" })
        assertEquals(both.split.tabs, both.open.take(2))
    }

    @Test
    fun `tabs of one kind are split where they are`() {
        val pinned = start.splitWith("P", "Q")
        assertEquals(listOf("Q", "P"), pinned.split.tabs)
        assertEquals(listOf("Q", "P"), pinned.space("A")?.pinned)
        // In a pinned split an ordinary tab gets pinned.
        val three = pinned.splitWith("1", "P")
        assertEquals(listOf("Q", "P", "1"), three.space("A")?.pinned)
        assertEquals("https://1.lt", three.tabs["1"]?.homeUrl)
        val essentials = start.splitWith("E", "F")
        assertEquals(listOf("F", "E"), essentials.essentials)
        // Nothing gets pinned into Essentials: a copy of the one it was dropped at is split.
        val beside = essentials.splitWith("1", "F")
        assertEquals(2, beside.splits.size)
        assertEquals("1", beside.splitOf("1")?.tabs?.last())
        assertEquals(listOf("F", "E"), beside.essentials)
    }

    @Test
    fun `a tab of a folder joins the one it is split with`() {
        val state = start.addFolder(Folder("D", "D")).move("P", Place.InFolder("D"))
        assertEquals(listOf("P", "Q"), state.splitWith("Q", "P").folders["D"]?.children)
        assertEquals(listOf("Q", "P", "D"), state.splitWith("P", "Q").space("A")?.pinned)
    }

    private val three = start.splitWith("2", "1").splitWith("3", "1")

    @Test
    fun `a split is left by closing, moving and taking out`() {
        assertEquals(listOf("1", "3"), three.closeTab("2").split.tabs)
        assertTrue(three.closeTab("2").closeTab("1").splits.isEmpty())
        val moved = three.move("1", Place.Open("B"))
        assertEquals(listOf("2", "3"), moved.split.tabs)
        assertEquals(listOf("1"), moved.space("B")?.tabs)
        val out = three.takeOut("1")
        assertEquals(listOf("2", "3"), out.split.tabs)
        assertEquals(listOf("2", "3", "1", "4", "5"), out.open)
        assertSame(three, three.takeOut("4"))
        val apart = three.unsplit(three.split.id)
        assertTrue(apart.splits.isEmpty())
        assertEquals(three.open, apart.open)
        assertSame(three, three.unsplit("missing"))
    }

    @Test
    fun `closing a shown tab stays with the rest of its split`() {
        assertEquals("1", three.closeTab("3", next = "4").selectedTab?.id)
        assertEquals("2", three.selectTab("1").closeTab("1").selectedTab?.id)
        assertEquals("4", three.selectTab("4").closeTab("1").selectedTab?.id)
    }

    @Test
    fun `nothing gets inside a split`() {
        assertEquals(listOf("1", "2", "3", "5", "4"), three.move("5", Place.Open("A"), 1).open)
        assertEquals(listOf("1", "2", "3", "new", "4", "5"), three.openTab(tab("new"), after = "1").open)
        assertEquals(listOf("5", "1", "2", "3", "4"), three.move("5", Place.Open("A"), 0).open)
    }

    @Test
    fun `a whole split is moved as one`() {
        val id = three.split.id
        assertEquals(listOf("4", "1", "2", "3", "5"), three.move(id, Place.Open("A"), 1).open)
        val away = three.move(id, Place.Open("B"))
        assertEquals(listOf("1", "2", "3"), away.space("B")?.tabs)
        assertEquals(three.split, away.split)
        assertEquals("4", away.space("A")?.selected)
        val pinned = three.move(id, Place.Pinned("A"), 1)
        assertEquals(listOf("P", "1", "2", "3", "Q"), pinned.space("A")?.pinned)
        assertEquals("https://2.lt", pinned.tabs["2"]?.homeUrl)
        assertEquals(listOf("E", "F", "1", "2", "3"), three.move(id, Place.Essentials).essentials)
    }

    @Test
    fun `a split gets among Essentials only as a whole`() {
        val almost = (1..8).fold(three) { state, n -> state.openTab(tab("n$n")).move("n$n", Place.Essentials) }
        assertEquals(10, almost.essentials.size)
        assertFalse(almost.fitsEssentials(almost.splitOf("1")!!.id))
        assertSame(almost, almost.move(almost.splitOf("1")!!.id, Place.Essentials))
        assertTrue(almost.fitsEssentials("1"))
    }

    @Test
    fun `a split goes along with its folder and its workspace`() {
        val state = start.splitWith("Q", "P").addFolder(Folder("D", "D")).let { it.move(it.split.id, Place.InFolder("D")) }
        assertEquals(listOf("P", "Q"), state.folders["D"]?.children)
        assertEquals(state.split, state.move("D", Place.Pinned("B")).split)
        assertEquals(state.split, state.unpackFolder("D").split)
        assertTrue(state.deleteFolder("D").splits.isEmpty())
        val gone = state.deleteSpace("A")
        assertTrue(gone.splits.isEmpty())
        assertTrue(state.split.id in gone.remembering(state).hidden)
        assertTrue(state.split.id in state.unsplit(state.split.id).remembering(state).closed)
    }

    @Test
    fun `only the layout can be edited`() {
        val id = three.split.id
        val turned = three.editSplit(id) { it.moving("1", "3", null) }
        assertEquals(turned.split.tabs, turned.open.take(3))
        assertNotEquals(three.open, turned.open)
        assertSame(three, three.editSplit(id) { it.keeping { tab -> tab != "1" }!! })
        assertSame(three, three.editSplit(id) { it.copy(id = "other") })
        assertSame(three, three.editSplit("missing") { it.laidOut(Grid.ROW) })
    }

    @Test
    fun `what is no split is taken apart`() {
        fun tidied(vararg splits: Split) = start.copy(splits = splits.associateBy { it.id }).tidied()
        assertTrue(tidied(Split.of("S", listOf("1", "missing"))).splits.isEmpty())
        // P is in another list.
        assertEquals(listOf("1", "2"), tidied(Split.of("S", listOf("1", "2", "P"))).split.tabs)
        assertEquals(listOf("1", "5"), tidied(Split.of("S", listOf("1", "5")), Split.of("T", listOf("5", "2"))).split.tabs)
        assertEquals(listOf("1", "5", "2", "3", "4"), tidied(Split.of("S", listOf("1", "5"))).open)
        val fine = start.copy(splits = mapOf("S" to Split.of("S", listOf("1", "2"))))
        assertSame(fine, fine.tidied())
    }

    @Test
    fun `Essentials of different containers are shown side by side as copies`() {
        val state = start.openTab(tab("w").copy(container = "work")).let { it.copy(essentials = it.essentials + "w").editSpace("A") { space -> space.copy(tabs = space.tabs - "w") } }
        val split = state.splitWith("w", state.essentials.first())
        assertEquals(state.essentials, split.essentials)
        assertTrue(split.split.tabs.all { it in split.space("A")!!.tabs })
    }
}
