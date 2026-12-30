package dev.zenmobile.browser.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserStateTest {
    private val start = BrowserState(listOf(Space("A", "A"), Space("B", "B")), "A")

    private fun tab(id: String) = Tab(id, "https://$id.lt")

    private fun BrowserState.with(vararg ids: String) = ids.reversed().fold(this) { state, id -> state.openTab(tab(id)) }

    @Test
    fun `a tab without a title is called by its address, but not by a password in it`() {
        assertEquals("delfi.lt/a", Tab("1", "https://delfi.lt/a/").name)
        assertEquals("router.lt/a@b", Tab("1", "http://admin:secret@router.lt/a@b").name)
        assertEquals("a@b", Tab("1", "about:blank", title = "a@b").name)
    }

    @Test
    fun `a new tab goes on top or right after its opener, and is shown`() {
        val state = start.with("1", "2").openTab(tab("3"), after = "1")
        assertEquals(listOf("1", "3", "2"), state.currentSpace.tabs)
        assertEquals("3", state.selectedTab?.id)
        assertEquals("1", start.with("1").openTab(tab("2"), select = false).selectedTab?.id)
        assertEquals(listOf("4"), state.openTab(tab("4"), spaceId = "B", after = "1", select = false).space("B")?.tabs)
    }

    @Test
    fun `a new tab is in its workspace's container unless told otherwise`() {
        val work = start.copy(spaces = listOf(Space("A", "A", container = "work"), Space("B", "B")))

        fun BrowserState.containers() = tabs.mapValues { it.value.container }
        val state =
            work
                .openTab(tab("1"))
                .openTab(tab("2").copy(container = "bank"))
                .openTab(tab("3"), container = null)
                .openTab(tab("4"), spaceId = "B")
                .openTab(tab("5"), spaceId = "A", after = "2")
        assertEquals(mapOf("1" to "work", "2" to "bank", "3" to null, "4" to null, "5" to "work"), state.containers())
        assertEquals("work", state.copy(spaces = start.spaces).tabs["1"]?.container)
    }

    @Test
    fun `only a tab in another container than its workspace is marked`() {
        val bank = Container("bank", "Bankas", "dollar", "green")
        val state =
            start
                .copy(spaces = listOf(Space("A", "A", container = "work"), Space("B", "B")), containers = mapOf("bank" to bank))
                .openTab(tab("1"))
                .openTab(tab("2").copy(container = "bank"))
                .openTab(tab("3").copy(container = "builtin-1"), spaceId = "B")

        fun BrowserState.marked(id: String) = shownContainer(tabs.getValue(id))
        assertNull(state.marked("1"))
        assertEquals(bank, state.marked("2"))
        assertEquals("Asmeninis", state.marked("3")?.name)
        assertEquals("work", state.move("1", Place.Open("B")).marked("1")?.id)
        assertEquals("work", state.shownContainer(state.tabs.getValue("1"), always = true)?.id)
        // Firefox's own first, then by name; those nothing is known about are in the list too.
        assertEquals(listOf("builtin-1", "bank", "work"), state.allContainers.map { it.id })
        assertEquals(emptyList<Container>(), start.allContainers)
    }

    @Test
    fun `starting with nothing on screen keeps every tab`() {
        val state = start.with("1", "2").selectTab("2")
        val begun = state.selectNothing()
        assertNull(begun.selectedTab)
        assertEquals(state.tabs, begun.tabs)
        assertEquals(state.currentSpace.tabs, begun.currentSpace.tabs)
        assertEquals("1", begun.selectTab("1").selectedTab?.id)
    }

    @Test
    fun `closing the shown tab shows its neighbour, then the empty workspace`() {
        val state = start.with("1", "2", "3").selectTab("2").closeTab("2")
        assertEquals("3", state.selectedTab?.id)
        assertEquals("1", state.closeTab("3").selectedTab?.id)
        val empty = state.closeTab("3").closeTab("1")
        assertNull(empty.selectedTab)
        assertTrue(empty.tabs.isEmpty())
    }

    @Test
    fun `closing the shown tab can lead back to the one it came from`() {
        val state = start.with("1", "2", "3").openTab(tab("new"), after = "1")
        assertEquals("1", state.closeTab("new", next = "1").selectedTab?.id)
        assertEquals("1", state.move("1", Place.Essentials).closeTab("new", next = "1").selectedTab?.id)
        // Not when it is gone, in another workspace, or the closed tab wasn't the one shown.
        assertEquals("2", state.closeTab("1").closeTab("new", next = "1").selectedTab?.id)
        assertEquals("2", state.move("1", Place.Open("B")).closeTab("new", next = "1").selectedTab?.id)
        assertEquals("3", state.selectTab("3").closeTab("new", next = "1").selectedTab?.id)
        assertEquals("2", state.closeTab("new", next = "new").selectedTab?.id)
    }

    @Test
    fun `the tabs in use are remembered, the last one first`() {
        val state = start.with("1", "2", "3").copy(recent = emptyList()).inUse().selectTab("3").inUse().selectTab("1").inUse()
        assertEquals(listOf("1", "3"), state.recent)
        assertSame(state, state.inUse())
        assertSame(state, state.selectSpace("B").let { empty -> empty.inUse().also { assertSame(empty, it) } }.let { state })
        val many = (1..60).fold(start) { all, id -> all.openTab(tab("$id")).inUse() }
        assertEquals((60 downTo 11).map { "$it" }, many.recent)
    }

    @Test
    fun `closing the shown tab can lead to the one used before it`() {
        val state = start.with("1", "2", "3").copy(recent = listOf("1", "gone", "3"))
        assertEquals("3", state.closeTab("1", lastUsed = true).selectedTab?.id)
        assertEquals("2", state.closeTab("1").selectedTab?.id)
        // The page that opened it goes first, and what is in another workspace doesn't count.
        assertEquals("2", state.closeTab("1", next = "2", lastUsed = true).selectedTab?.id)
        assertEquals("2", state.move("3", Place.Open("B")).closeTab("1", lastUsed = true).selectedTab?.id)
        assertEquals("1", state.closeTab("3", lastUsed = true).selectedTab?.id)
    }

    @Test
    fun `closing another tab keeps the shown one`() {
        assertEquals("1", start.with("1", "2").closeTab("2").selectedTab?.id)
    }

    @Test
    fun `a pinned tab remembers the address it returns to`() {
        val pinned = start.with("1").move("1", Place.Pinned("A"))
        assertEquals("https://1.lt", pinned.tabs["1"]?.homeUrl)
        val moved = pinned.editTab("1") { it.copy(url = "https://1.lt/b") }.move("1", Place.Essentials)
        assertEquals("https://1.lt", moved.tabs["1"]?.homeUrl)
        assertNull(moved.move("1", Place.Open("B")).tabs["1"]?.homeUrl)
    }

    @Test
    fun `a tab put to sleep is left for the one used before it that is awake`() {
        val state = start.with("1", "2", "3").move("1", Place.Essentials).selectTab("1").copy(recent = listOf("1", "gone", "2", "3"))
        assertEquals("2", state.leave(listOf("1")) { true }.selectedTab?.id)
        assertEquals("3", state.leave(listOf("1")) { it == "3" }.selectedTab?.id)
        assertEquals(state.currentSpace.tabs.first(), state.leave(listOf("1")) { false }.selectedTab?.id)
        // What is in another workspace doesn't count, and one that isn't shown changes nothing.
        assertEquals("3", state.move("2", Place.Open("B")).leave(listOf("1")) { true }.selectedTab?.id)
        assertEquals("1", state.leave(listOf("2")) { true }.selectedTab?.id)
    }

    @Test
    fun `pinned tabs go home, others stay`() {
        val state = start.with("1", "2").move("1", Place.Pinned("A")).run { listOf("1", "2").fold(this) { all, id -> all.editTab(id) { it.at("https://$id.lt/b", "B") } } }
        val home = state.sendHome()
        assertEquals(listOf("https://1.lt", "https://2.lt/b"), listOf("1", "2").map { home.tabs[it]?.url })
        assertEquals(listOf("", "B"), listOf("1", "2").map { home.tabs[it]?.title })
        assertEquals("https://1.lt/b", state.sendHome(listOf("2")).tabs["1"]?.url)
        assertSame(home, home.sendHome())
    }

    @Test
    fun `an Essential opens in the current workspace`() {
        val state = start.with("1", "2").move("1", Place.Essentials).selectSpace("B").selectTab("1")
        assertEquals("B", state.currentSpaceId)
        assertEquals("1", state.selectedTab?.id)
        // Leaving Essentials for workspace A, it can't stay on screen in B.
        assertNull(state.move("1", Place.Open("A")).space("B")?.selected)
    }

    @Test
    fun `selecting a tab goes to its workspace`() {
        val state = start.with("1").selectSpace("B").selectTab("1")
        assertEquals("A", state.currentSpaceId)
        assertSame(state, state.selectTab("missing"))
    }

    @Test
    fun `a tab moved to another workspace is no longer shown in the old one`() {
        val state = start.with("1", "2").selectTab("1").move("1", Place.Open("B"))
        assertEquals("2", state.space("A")?.selected)
        assertEquals(listOf("1"), state.space("B")?.tabs)
    }

    @Test
    fun `reordering counts places without the moved tab`() {
        val state = start.with("1", "2", "3")
        assertEquals(listOf("2", "1", "3"), state.move("1", Place.Open("A"), 1).currentSpace.tabs)
        assertEquals(listOf("2", "3", "1"), state.move("1", Place.Open("A"), 99).currentSpace.tabs)
        assertEquals(listOf("3", "1", "2"), state.move("3", Place.Open("A"), 0).currentSpace.tabs)
    }

    @Test
    fun `Essentials hold at most twelve`() {
        val ids = (1..13).map { "$it" }
        val full = ids.fold(start.with(*ids.toTypedArray())) { state, id -> state.move(id, Place.Essentials) }
        assertEquals(12, full.essentials.size)
        assertEquals(listOf("13"), full.currentSpace.tabs)
        // Reordering inside full Essentials still works.
        assertEquals("12", full.move("12", Place.Essentials, 0).essentials.first())
    }

    /** Workspaces A and C without a container, B with one; "x" is of a container no workspace has. */
    private val contained =
        BrowserState(listOf(Space("A", "A"), Space("B", "B", container = "work"), Space("C", "C")), "A").let { state ->
            val containers = listOf("home" to null, "job" to "work", "x" to "bank")
            state.copy(tabs = containers.associate { (id, container) -> id to tab(id).copy(container = container) }, essentials = containers.map { it.first })
        }

    @Test
    fun `a workspace shows the Essentials of its container`() {
        assertEquals(listOf(listOf("home", "x"), listOf("job"), listOf("home", "x")), contained.spaces.map(contained::essentialsOf))
        // The container is somebody's now.
        val owned = contained.editSpace("C") { it.copy(container = "bank") }
        assertEquals(listOf(listOf("home"), listOf("job"), listOf("x")), owned.spaces.map(owned::essentialsOf))
    }

    @Test
    fun `an Essential opens where it is shown`() {
        assertEquals("B", contained.selectTab("job").currentSpaceId)
        assertEquals("job", contained.selectTab("job").selectedTab?.id)
        assertEquals("C", contained.selectSpace("C").selectTab("home").currentSpaceId)
        assertEquals("A", contained.selectSpace("B").selectTab("x").currentSpaceId)
        // Nobody shows it: better here than not at all.
        val hidden = contained.copy(spaces = contained.spaces.map { it.copy(container = "work") }, currentSpaceId = "C")
        assertEquals("C", hidden.selectTab("home").currentSpaceId)
    }

    @Test
    fun `only a tab of the same container joins the Essentials on screen`() {
        val state = contained.openTab(tab("a")).openTab(tab("b"), "B", select = false).openTab(tab("own").copy(container = "bank"))
        assertEquals(listOf(null, "work", "bank"), listOf("a", "b", "own").map { state.tabs[it]?.container })
        assertEquals(listOf(true, false, false, false), listOf("a", "b", "own", "missing").map(state::fitsEssentials))
        assertSame(state, state.move("b", Place.Essentials))
        assertEquals(listOf("b", "job"), state.selectSpace("B").move("b", Place.Essentials, 0).let { it.essentialsOf(it.currentSpace) })
        // An Essential of another container still can be put elsewhere, and leaves the workspaces that showed it.
        val left = state.selectTab("job").move("job", Place.Pinned("A"))
        assertNull(left.essentialsOf(left.spaces[1]).firstOrNull())
        assertEquals("b", left.space("B")?.selected)
    }

    @Test
    fun `each container has its own room for Essentials`() {
        val ids = (1..12).map { "$it" }
        val full = ids.fold(start.with(*ids.toTypedArray())) { state, id -> state.move(id, Place.Essentials) }
        val other = full.editSpace("B") { it.copy(container = "work") }.selectSpace("B").openTab(tab("b"))
        assertEquals(listOf("b"), other.move("b", Place.Essentials).let { it.essentialsOf(it.currentSpace) })
        assertEquals(false, full.openTab(tab("c")).fitsEssentials("c"))
    }

    private val nested =
        start
            .with("1", "2", "3")
            .addFolder(Folder("F", "F"))
            .addFolder(Folder("G", "G"))
            .move("G", Place.InFolder("F"))
            .move("1", Place.InFolder("F"), 0)
            .move("2", Place.InFolder("G"))

    @Test
    fun `Essentials can be the same in every workspace`() {
        val separate =
            BrowserState(listOf(Space("A", "A"), Space("W", "W", container = "work")), "W")
                .openTab(tab("w"))
                .openTab(tab("other"))
                .move("w", Place.Essentials)
                .openTab(tab("a"), spaceId = "A")
        assertEquals(listOf(emptyList(), listOf("w")), separate.spaces.map(separate::essentialsOf))
        assertTrue(!separate.selectSpace("A").fitsEssentials("other"))
        val shared = separate.keepEssentialsSeparate(false)
        assertEquals(listOf(listOf("w"), listOf("w")), shared.spaces.map(shared::essentialsOf))
        assertTrue(shared.selectSpace("A").fitsEssentials("other"))
        assertSame(shared, shared.keepEssentialsSeparate(false))

        // Separate again, a workspace can't stay on an Essential of another one.
        val both = shared.selectSpace("A").selectTab("w").selectSpace("W").selectTab("w")
        assertEquals(listOf("w", "w"), both.spaces.map { it.selected })
        assertEquals(listOf("a", "w"), both.keepEssentialsSeparate(true).spaces.map { it.selected })
    }

    @Test
    fun `folders nest but never into themselves`() {
        assertEquals(listOf("1", "2"), nested.tabsInside("F"))
        assertEquals("A", nested.spaceOf("2")?.id)
        assertEquals(listOf("1", "2", "3"), nested.tabsOf(nested.currentSpace))
        assertSame(nested, nested.move("F", Place.InFolder("G")))
        assertSame(nested, nested.move("F", Place.InFolder("F")))
        assertSame(nested, nested.move("F", Place.Essentials))
        assertSame(nested, nested.move("F", Place.Open("A")))
    }

    @Test
    fun `a folder moves with its tabs`() {
        val state = nested.selectTab("2").move("F", Place.Pinned("B"))
        assertEquals("B", state.spaceOf("2")?.id)
        assertEquals("3", state.space("A")?.selected)
    }

    @Test
    fun `unpacking a folder keeps its items, deleting it doesn't`() {
        assertEquals(listOf("1", "G"), nested.unpackFolder("F").currentSpace.pinned)
        val deleted = nested.deleteFolder("F")
        assertEquals(setOf("3"), deleted.tabs.keys)
        assertTrue(deleted.folders.isEmpty())
        assertTrue(deleted.currentSpace.pinned.isEmpty())
    }

    @Test
    fun `deleting a workspace removes only its own items`() {
        val state = nested.openTab(tab("9"), spaceId = "B").move("3", Place.Essentials).deleteSpace("A")
        assertEquals(setOf("3", "9"), state.tabs.keys)
        assertTrue(state.folders.isEmpty())
        assertEquals("B", state.currentSpaceId)
        assertSame(state, state.deleteSpace("B"))
    }

    @Test
    fun `workspaces are added at the end and reordered`() {
        val state = start.addSpace(Space("C", "C"))
        assertEquals("C", state.currentSpaceId)
        assertEquals(listOf("C", "A", "B"), state.moveSpace("C", 0).spaces.map { it.id })
    }

    @Test
    fun `a new address takes the old title away and a new site the icon too`() {
        val tab = Tab("1", "https://zen.lt/a", title = "A", iconUrl = "https://zen.lt/icon.png")
        assertEquals(tab, tab.at("https://zen.lt/a", null))
        assertEquals("B", tab.at("https://zen.lt/a", "B").title)
        assertEquals(tab.copy(url = "https://zen.lt/b", title = ""), tab.at("https://zen.lt/b", null))
        assertEquals(Tab("1", "https://kitas.lt/", title = "Kitas"), tab.at("https://kitas.lt/", "Kitas"))
    }

    @Test
    fun `closing open tabs keeps pinned ones`() {
        val state = start.with("1", "2").move("1", Place.Pinned("A")).selectTab("2").closeOpenTabs("A")
        assertEquals(setOf("1"), state.tabs.keys)
        assertNull(state.selectedTab)
    }
}
