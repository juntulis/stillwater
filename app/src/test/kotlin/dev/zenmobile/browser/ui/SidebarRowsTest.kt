package dev.zenmobile.browser.ui

import dev.zenmobile.browser.model.BrowserState
import dev.zenmobile.browser.model.Folder
import dev.zenmobile.browser.model.Place
import dev.zenmobile.browser.model.Position
import dev.zenmobile.browser.model.Space
import dev.zenmobile.browser.model.Split
import dev.zenmobile.browser.model.Tab
import dev.zenmobile.browser.model.addFolder
import dev.zenmobile.browser.model.editFolder
import dev.zenmobile.browser.model.editSpace
import dev.zenmobile.browser.model.move
import dev.zenmobile.browser.model.openTab
import dev.zenmobile.browser.model.selectTab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SidebarRowsTest {
    /** Pinned: 1, F(2, G(3)); open: 4, 5, 6. */
    private val state =
        listOf("6", "5", "4", "3", "2", "1")
            .fold(BrowserState(listOf(Space("A", "A"), Space("B", "B")), "A")) { state, id -> state.openTab(Tab(id, "https://$id.lt")) }
            .move("1", Place.Pinned("A"))
            .addFolder(Folder("F", "F"))
            .addFolder(Folder("G", "G"))
            .move("2", Place.InFolder("F"))
            .move("G", Place.InFolder("F"))
            .move("3", Place.InFolder("G"))
            .selectTab("4")

    /** 4 and 5 side by side. */
    private val splitUp = state.copy(splits = mapOf("S" to Split.of("S", listOf("4", "5"))))

    private fun BrowserState.lines() = pinnedRows(currentSpace).map { it.id to it.depth }

    @Test
    fun `folders are indented`() {
        assertEquals(listOf("1" to 0, "F" to 0, "2" to 1, "G" to 1, "3" to 2), state.lines())
    }

    @Test
    fun `the line of the tab on screen is found`() {
        fun BrowserState.line(id: String?) = lineShowing(id, pinnedRows(currentSpace), openRows(currentSpace), between = 2)
        // The name, 1, F, 2, G, 3, the line and the button come before 4.
        assertEquals(listOf(1, 3, 8, 10), listOf("1", "2", "4", "6").map(state::line))
        assertEquals(listOf(8, 8, 9), listOf("4", "5", "6").map(splitUp::line))
        assertNull(state.line("F?"))
        assertNull(state.line(null))
    }

    @Test
    fun `a collapsed folder still shows the tab on screen`() {
        val folded = state.editFolder("F") { it.copy(collapsed = true) }
        assertEquals(listOf("1" to 0, "F" to 0), folded.lines())
        assertEquals(listOf("1" to 0, "F" to 0, "3" to 1), folded.selectTab("3").lines())
    }

    @Test
    fun `a collapsed pinned part still shows the tab on screen`() {
        val folded = state.editSpace("A") { it.copy(pinnedCollapsed = true) }
        assertEquals(emptyList<Pair<String, Int>>(), folded.lines())
        assertEquals(listOf("3" to 0), folded.selectTab("3").lines())
    }

    @Test
    fun `a split is one line, in any list`() {
        assertEquals(listOf("S", "6"), splitUp.openRows(splitUp.currentSpace).map { it.id })
        val row = splitUp.openRows(splitUp.currentSpace).first() as SidebarRow.SplitRow
        assertEquals(listOf("4", "5"), row.tabs.map { it.id })
        assertEquals("4", row.key)
        assertEquals(listOf("1" to 0, "S" to 0, "F" to 0, "2" to 1, "G" to 1, "3" to 2), splitUp.move("S", Place.Pinned("A"), 1).lines())
        assertEquals(listOf("1" to 0, "F" to 0, "2" to 1, "S" to 1, "G" to 1, "3" to 2), splitUp.move("S", Place.InFolder("F"), 1).lines())
    }

    @Test
    fun `without splits every open tab has its line`() {
        assertEquals(listOf("4", "5", "6"), state.openRows(state.currentSpace).map { it.id })
    }

    @Test
    fun `a split of Essentials is one tile`() {
        val essentials = splitUp.move("6", Place.Essentials).move("S", Place.Essentials)
        assertEquals(listOf("6", "S"), essentials.essentialRows(essentials.currentSpace).map { it.id })
    }

    @Test
    fun `whatever is collapsed shows the whole split on screen`() {
        val folded = splitUp.move("S", Place.InFolder("G")).editFolder("F") { it.copy(collapsed = true) }
        assertEquals(listOf("1" to 0, "F" to 0, "S" to 1), folded.selectTab("5").lines())
        assertEquals(listOf("1" to 0, "F" to 0, "3" to 1), folded.selectTab("3").lines())
        assertEquals(listOf("1" to 0, "F" to 0), folded.selectTab("6").lines())
        assertEquals(listOf("S" to 0), folded.selectTab("5").editSpace("A") { it.copy(pinnedCollapsed = true) }.lines())
    }

    private fun drop(
        id: String,
        zone: DropZone,
        edge: DropEdge = DropEdge.BEFORE,
    ) = state.dropPosition(id, zone, edge)

    private fun openAfter(
        id: String,
        target: String,
        edge: DropEdge,
    ) = drop(id, DropZone.Item(target), edge)!!.let { state.move(id, it.place, it.index).currentSpace.tabs }

    @Test
    fun `an item lands exactly where the line shows, from above and from below`() {
        assertEquals(listOf("5", "4", "6"), openAfter("4", "5", DropEdge.AFTER))
        assertEquals(listOf("5", "4", "6"), openAfter("4", "6", DropEdge.BEFORE))
        assertEquals(listOf("6", "4", "5"), openAfter("6", "4", DropEdge.BEFORE))
        assertEquals(listOf("4", "6", "5"), openAfter("6", "4", DropEdge.AFTER))
        assertNull(drop("4", DropZone.Item("4")))
    }

    @Test
    fun `folders take items inside, and at their start when open`() {
        assertEquals(Position(Place.InFolder("F"), 2), drop("4", DropZone.Item("F"), DropEdge.INSIDE))
        assertEquals(Position(Place.InFolder("F"), 0), drop("4", DropZone.Item("F"), DropEdge.AFTER))
        val folded = state.editFolder("F") { it.copy(collapsed = true) }
        assertEquals(Position(Place.Pinned("A"), 2), folded.dropPosition("4", DropZone.Item("F"), DropEdge.AFTER))
    }

    @Test
    fun `the areas between lists are targets too`() {
        assertEquals(Position(Place.Essentials, 0), drop("4", DropZone.Essentials))
        assertEquals(Position(Place.Pinned("A"), 0), drop("4", DropZone.PinnedStart("A")))
        assertEquals(Position(Place.Pinned("A"), 2), drop("4", DropZone.PinnedEnd("A")))
        assertEquals(Position(Place.Open("A"), 0), drop("1", DropZone.OpenStart("A")))
        assertEquals(Position(Place.Open("A"), 2), drop("4", DropZone.OpenEnd("A")))
    }

    @Test
    fun `dropped on a workspace, a tab stays what it was`() {
        assertEquals(Place.Open("B"), drop("4", DropZone.SpaceIcon("B"))?.place)
        assertEquals(Place.Pinned("B"), drop("3", DropZone.SpaceIcon("B"))?.place)
        assertNull(drop("4", DropZone.SpaceIcon("A")))
    }

    private fun BrowserState.openAfter(
        id: String,
        target: String,
        edge: DropEdge,
    ) = dropPosition(id, DropZone.Item(target), edge)!!.let { move(id, it.place, it.index) }.also { assertEquals(splits, it.splits) }.currentSpace.tabs

    @Test
    fun `an item lands before or after a whole split`() {
        assertEquals(Position(Place.Open("A"), 0), splitUp.dropPosition("6", DropZone.Item("S"), DropEdge.BEFORE))
        assertEquals(Position(Place.Open("A"), 2), splitUp.dropPosition("1", DropZone.Item("S"), DropEdge.AFTER))
        assertEquals(listOf("6", "4", "5"), splitUp.openAfter("6", "S", DropEdge.BEFORE))
        assertEquals(listOf("4", "5", "1", "6"), splitUp.openAfter("1", "S", DropEdge.AFTER))
        // From above: the item itself isn't counted.
        val below = splitUp.move("S", Place.Open("A"), 1)
        assertEquals(listOf("4", "5", "6"), below.openAfter("6", "S", DropEdge.AFTER))
        assertEquals(listOf("6", "4", "5"), below.openAfter("6", "S", DropEdge.BEFORE))
    }

    @Test
    fun `a dragged split lands where the line shows, without its own tabs counted`() {
        assertEquals(Position(Place.Open("A"), 1), splitUp.dropPosition("S", DropZone.Item("6"), DropEdge.AFTER))
        assertEquals(Position(Place.Open("A"), 0), splitUp.dropPosition("S", DropZone.Item("6"), DropEdge.BEFORE))
        assertEquals(Position(Place.Open("A"), 1), splitUp.dropPosition("S", DropZone.OpenEnd("A"), DropEdge.INSIDE))
        assertEquals(listOf("6", "4", "5"), splitUp.openAfter("S", "6", DropEdge.AFTER))
        assertNull(splitUp.dropPosition("S", DropZone.Item("S"), DropEdge.AFTER))
        assertEquals(Position(Place.InFolder("F"), 2), splitUp.dropPosition("S", DropZone.Item("F"), DropEdge.INSIDE))
        assertEquals(Position(Place.Pinned("A"), 1), splitUp.dropPosition("S", DropZone.Item("1"), DropEdge.AFTER))
        val inFolder = splitUp.move("S", Place.InFolder("F"), 0)
        assertEquals(Position(Place.InFolder("F"), 2), inFolder.dropPosition("S", DropZone.Item("F"), DropEdge.INSIDE))
    }

    @Test
    fun `a split is dropped among Essentials and on workspaces like a tab`() {
        assertEquals(Position(Place.Essentials, 0), splitUp.dropPosition("S", DropZone.Essentials, DropEdge.INSIDE))
        assertEquals(Position(Place.Open("B"), 0), splitUp.dropPosition("S", DropZone.SpaceIcon("B"), DropEdge.INSIDE))
        assertNull(splitUp.dropPosition("S", DropZone.SpaceIcon("A"), DropEdge.INSIDE))
        assertEquals(Place.Pinned("B"), splitUp.move("S", Place.Pinned("A")).dropPosition("S", DropZone.SpaceIcon("B"), DropEdge.INSIDE)?.place)
        val essentials = splitUp.move("6", Place.Essentials).move("S", Place.Essentials)
        assertEquals(Position(Place.Essentials, 1), essentials.dropPosition("S", DropZone.Essentials, DropEdge.INSIDE))
        assertEquals(Position(Place.Essentials, 2), essentials.dropPosition("6", DropZone.Item("S"), DropEdge.AFTER))
    }

    @Test
    fun `tabs are found by any word, without accents, everywhere`() {
        val named =
            BrowserState(listOf(Space("A", "A"), Space("B", "B")), "A")
                .openTab(Tab("1", "https://ltu.lt", "Žemėlapis Vilnius"))
                .openTab(Tab("2", "https://news.lt/vilnius", "Naujienos"), spaceId = "B", select = false)
                .openTab(Tab("3", "https://zen.lt", "Zen"))
        assertEquals(listOf("1", "2"), named.suggestTabs("vilnius").map { it.id })
        assertEquals(listOf("1"), named.suggestTabs("zemel LTU").map { it.id })
        assertEquals(listOf("1"), named.suggestTabs(" ").map { it.id })
        assertEquals(emptyList<String>(), named.suggestTabs("zen").map { it.id })
    }

    @Test
    fun `Essentials of other containers are offered only when typed`() {
        val essential = Tab("job", "https://job.lt", "Darbas", container = "work")
        val one = BrowserState(listOf(Space("A", "A"), Space("B", "B", container = "work")), "A", listOf("job"), mapOf("job" to essential))
        assertEquals(emptyList<String>(), one.suggestTabs("").map { it.id })
        assertEquals(listOf("job"), one.suggestTabs("darbas").map { it.id })
        assertEquals(listOf("job"), one.copy(currentSpaceId = "B").suggestTabs("").map { it.id })
    }

    @Test
    fun `all folders are listed, collapsed ones too`() {
        val folded = state.editFolder("F") { it.copy(collapsed = true) }
        assertEquals(listOf("F", "G"), folded.foldersOf(folded.currentSpace).map { it.id })
    }
}
