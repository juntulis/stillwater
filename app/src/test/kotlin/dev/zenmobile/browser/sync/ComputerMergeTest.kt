package dev.zenmobile.browser.sync

import dev.zenmobile.browser.model.BrowserState
import dev.zenmobile.browser.model.Container
import dev.zenmobile.browser.model.Folder
import dev.zenmobile.browser.model.Grid
import dev.zenmobile.browser.model.Place
import dev.zenmobile.browser.model.Side
import dev.zenmobile.browser.model.Space
import dev.zenmobile.browser.model.Split
import dev.zenmobile.browser.model.StateJson
import dev.zenmobile.browser.model.Tab
import dev.zenmobile.browser.model.addFolder
import dev.zenmobile.browser.model.closeTab
import dev.zenmobile.browser.model.deleteFolder
import dev.zenmobile.browser.model.deleteSpace
import dev.zenmobile.browser.model.editFolder
import dev.zenmobile.browser.model.editSpace
import dev.zenmobile.browser.model.editSplit
import dev.zenmobile.browser.model.editTab
import dev.zenmobile.browser.model.move
import dev.zenmobile.browser.model.openTab
import dev.zenmobile.browser.model.remembering
import dev.zenmobile.browser.model.selectSpace
import dev.zenmobile.browser.model.selectTab
import dev.zenmobile.browser.model.splitWith
import dev.zenmobile.browser.model.takeOut
import dev.zenmobile.browser.model.tidied
import dev.zenmobile.browser.model.unsplit
import dev.zenmobile.sync.ZenSnapshot
import dev.zenmobile.sync.ZenWire
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ComputerMergeTest {
    /** The computer: two workspaces, a folder, a split and an Essential. */
    private val computer =
        mapOf(
            space("A", "p1", "F", "split", "t1", "t2"),
            space("B", "b1"),
            folder("F", "f1", "f2"),
            tab("e", "essential" to true, "workspaceUuid" to null),
            tab("p1"),
            tab("f1", "folderId" to "F"),
            tab("f2", "folderId" to "F"),
            tab("s1", "pinned" to false),
            tab("s2", "pinned" to false),
            tab("t1", "pinned" to false),
            tab("t2", "pinned" to false),
            tab("b1", "pinned" to false, "workspaceUuid" to "B"),
            split("split", "s1", "s2"),
            layout("A", "B"),
        )

    private val phone = BrowserState.initial()
    private val first = phone.take(Known(), snapshot(computer))
    private val synced = first.state

    private fun record(
        kind: String,
        id: String,
        vararg fields: Pair<String, Any?>,
    ) = id to ZenWire.cleartext(id, kind, JSONObject().apply { fields.forEach { (key, value) -> put(key, value ?: JSONObject.NULL) } })

    private fun tab(
        id: String,
        vararg fields: Pair<String, Any?>,
    ) = record("tab", id, "tabId" to id, "url" to "https://$id.lt/", "title" to id, "pinned" to true, "workspaceUuid" to "A", *fields)

    private fun space(
        id: String,
        vararg children: String,
    ) = record("space", id, "uuid" to id, "name" to "Space $id", "children" to JSONArray(children.toList()))

    private fun folder(
        id: String,
        vararg children: String,
    ) = record("folder", id, "folderId" to id, "name" to "Folder", "workspaceUuid" to "A", "children" to JSONArray(children.toList()))

    private fun split(
        id: String,
        vararg tabs: String,
        grid: String = "grid",
    ) = record("split", id, "splitId" to id, "gridType" to grid, "tabs" to JSONArray(tabs.toList()), "pinned" to false, "workspaceUuid" to "A")

    private fun layout(vararg spaces: String) =
        record("layout", "layout", "spaces" to JSONArray(spaces.toList()), "essentials" to JSONObject().put("default", JSONArray(listOf("e"))))

    private fun snapshot(
        records: Map<String, JSONObject>,
        deleted: Set<String> = emptySet(),
        unreadable: Set<String> = emptySet(),
    ): ZenSnapshot {
        // As read from the server: never the same objects twice.
        val fresh = records.mapValues { JSONObject(it.value.toString()) }
        return ZenSnapshot(fresh.values.mapNotNull(ZenWire::decode), fresh, deleted, unreadable, emptyMap(), null)
    }

    private fun BrowserState.takes(
        vararg changes: Pair<String, JSONObject>,
        deleted: Set<String> = emptySet(),
        busy: Set<String> = emptySet(),
    ) = take(first.known, snapshot(computer - deleted + changes, deleted)) { it in busy }.state

    /** As the browser does it: what is gone is remembered. */
    private fun BrowserState.closing(change: BrowserState.() -> BrowserState) = change().remembering(this)

    /** Every id is in one place, and nothing is lost when it is saved. */
    private fun assertWhole(state: BrowserState) {
        val listed = state.essentials + state.spaces.flatMap { it.pinned + it.tabs } + state.folders.values.flatMap { it.children }
        assertEquals((state.tabs.keys + state.folders.keys).sorted(), listed.sorted())
        assertEquals(state, state.tidied())
        assertEquals(state, StateJson.decode(StateJson.encode(state)))
    }

    private val BrowserState.side: List<String> get() = splits["split"]?.tabs.orEmpty()

    @Test
    fun `tabs side by side there are side by side here`() {
        assertEquals(Split.of("split", listOf("s1", "s2")), synced.splits["split"])
        assertWhole(synced)
        val more = synced.takes(split("split", "s1", "s2", "t2"), split("pins", "p1", "f1"), split("lone", "t1", "missing"))
        // What isn't in one list can't be shown as one here.
        assertEquals(setOf("split"), more.splits.keys)
        assertEquals(listOf("s1", "s2", "t2"), more.side)
        assertEquals(listOf("s1", "s2", "t2", "t1"), more.currentSpace.tabs)
        assertWhole(more)
        val five = synced.takes(tab("t3", "pinned" to false), split("split", "s1", "s2", "t2", "t1", "t3"))
        assertEquals(listOf("s1", "s2", "t2", "t1"), five.side)
        // A phone that got everything before it knew about splits.
        val old = synced.copy(splits = emptyMap()).take(first.known, snapshot(computer)).state
        assertEquals(synced, old)
    }

    @Test
    fun `what changed in a split there changes here, and the sizes stay`() {
        val own = synced.editSplit("split") { it.resizing(it.gaps().single(), 20f) }
        assertEquals(own, own.takes())
        assertEquals(own.splits, own.takes(tab("s1", "pinned" to false, "title" to "New")).splits)
        val more = own.takes(split("split", "s1", "s2", "t1"))
        assertEquals(own.splits.getValue("split").adding("t1"), more.splits["split"])
        assertEquals(Split.of("split", listOf("s2", "s1")), own.takes(split("split", "s2", "s1")).splits["split"])
        assertEquals(Split.of("split", listOf("s1", "s2"), Grid.COLUMN), own.takes(split("split", "s1", "s2", grid = "hsep")).splits["split"])
        assertEquals(Split.of("split", listOf("s1", "t1")), own.takes(split("split", "s1", "t1")).splits["split"])
        assertTrue(own.takes(split("split", "s1")).splits.isEmpty())
        val gone = own.takes(deleted = setOf("split"))
        assertTrue(gone.splits.isEmpty() && "s1" in gone.tabs && "s2" in gone.tabs)
        // Merely missing.
        assertEquals(own.splits, own.take(first.known, snapshot(computer - "split")).state.splits)
    }

    @Test
    fun `both sides may change a split`() {
        val three = computer + split("split", "s1", "s2", "t1")
        val before = synced.take(first.known, snapshot(three))
        val out = before.state.closing { takeOut("s2") }
        val both = out.take(before.known, snapshot(three + tab("t3", "pinned" to false) + split("split", "s1", "s2", "t1", "t3")))
        assertEquals(listOf("s1", "t1", "t3"), both.state.side)
        assertWhole(both.state)
        val own = synced.closing { splitWith("t2", "t1") }
        val mine = own.splits.keys.single { it != "split" }
        // The computer's has the tab; the phone's is none without it.
        val taken = own.takes(split("split", "s1", "s2", "t1"))
        assertEquals(setOf("split"), taken.splits.keys)
        assertEquals(setOf("split", mine), own.takes(split("split", "s2", "s1")).splits.keys)
    }

    @Test
    fun `when both sides fill a split, the computer's tabs have their place in it`() {
        val shown = synced.closing { splitWith("t1", "s1").splitWith("t2", "s1") }
        val five = shown.takes(tab("t3", "pinned" to false), split("split", "s1", "s2", "t3"))
        assertEquals(4, five.side.size)
        assertTrue(five.side.containsAll(listOf("s1", "s2", "t3")))
        assertWhole(five)
        // One on screen stays there, even if the computer has closed it.
        val last = shown.editSplit("split") { it.moving("s2", over = "t2", Side.RIGHT) }
        val late = last.selectTab("s2").take(first.known, snapshot(computer - "s2" + tab("t3", "pinned" to false) + split("split", "s1", "t3"), deleted = setOf("s2")))
        assertEquals(4, late.state.side.size)
        assertTrue(late.state.side.containsAll(listOf("s1", "s2", "t3")))
    }

    @Test
    fun `a split taken apart here stays so until the computer changes it`() {
        val own = synced.closing { unsplit("split") }
        val same = own.take(first.known, snapshot(computer))
        assertTrue(same.state.splits.isEmpty())
        assertEquals(setOf("split"), same.state.closed)
        val again = same.state.take(same.known, snapshot(computer + split("split", "s1", "s2", "t1")))
        assertEquals(listOf("s1", "s2", "t1"), again.state.side)
        assertTrue(again.state.closed.isEmpty())
        val elsewhere = synced.closing { move("s1", Place.Open("B")) }
        assertTrue(elsewhere.takes().splits.isEmpty())
        assertEquals(Place.Open("B"), elsewhere.takes().positionOf("s1")?.place)
    }

    @Test
    fun `pages beside the selected one aren't closed either while they are on screen`() {
        val shown = synced.selectTab("s1")
        val closed = snapshot(computer - "s2" - "split", deleted = setOf("s2", "split"))
        val held = shown.take(first.known, closed)
        assertEquals(listOf("s1", "s2"), held.state.side)
        assertEquals("https://s2.lt/", held.state.takes(tab("s2", "pinned" to false, "url" to "https://s2.lt/new")).tabs["s2"]?.url)
        val free = held.state.selectTab("t1").take(held.known, closed)
        assertTrue(free.state.splits.isEmpty() && "s2" !in free.state.tabs && "s1" in free.state.tabs)
        assertEquals("https://s2.lt/new", synced.takes(tab("s2", "pinned" to false, "url" to "https://s2.lt/new")).tabs["s2"]?.url)
        // The split goes on without it.
        val two = snapshot(computer - "s2" + split("split", "s1", "t1"), deleted = setOf("s2"))
        val still = shown.take(first.known, two)
        assertEquals(listOf("s1", "s2", "t1"), still.state.side)
        assertEquals(listOf("s1", "t1"), still.state.selectTab("t2").take(still.known, two).state.side)
    }

    @Test
    fun `everything arrives where Zen has it, instead of the empty starting workspace`() {
        assertEquals(listOf("A", "B"), synced.spaces.map { it.id })
        assertEquals("A", synced.currentSpaceId)
        val space = synced.currentSpace
        assertEquals("Space A", space.name)
        assertEquals(listOf("p1", "F"), space.pinned)
        assertEquals(listOf("s1", "s2", "t1", "t2"), space.tabs)
        assertEquals(listOf("f1", "f2"), synced.folders["F"]?.children)
        assertEquals(listOf("e"), synced.essentials)
        assertEquals("https://p1.lt/", synced.tabs["p1"]?.homeUrl)
        assertEquals("https://f1.lt/", synced.tabs["f1"]?.homeUrl)
        assertNull(synced.tabs["t1"]?.homeUrl)
        assertNull(synced.selectedTab)
        assertWhole(synced)
    }

    @Test
    fun `each workspace gets the Essentials of its container`() {
        val records =
            computer +
                mapOf(
                    record("space", "B", "uuid" to "B", "name" to "Space B", "children" to JSONArray(listOf("b1")), "containerGuid" to "work"),
                    tab("job", "essential" to true, "workspaceUuid" to null, "containerGuid" to "work"),
                    tab("b1", "pinned" to false, "workspaceUuid" to "B", "containerGuid" to "work"),
                    record(
                        "layout",
                        "layout",
                        "spaces" to JSONArray(listOf("A", "B")),
                        "essentials" to JSONObject().put("work", JSONArray(listOf("job"))).put("default", JSONArray(listOf("e"))),
                    ),
                )

        fun shown(state: BrowserState) = state.spaces.map(state::essentialsOf)
        val fresh = phone.take(Known(), snapshot(records))
        assertEquals(listOf(listOf("e"), listOf("job")), shown(fresh.state))
        assertEquals("work", fresh.state.tabs["b1"]?.container)
        assertWhole(fresh.state)

        // Saved by a version that didn't know of containers, though it had seen the same records.
        val old = fresh.state.copy(tabs = fresh.state.tabs.mapValues { it.value.copy(container = null) }, spaces = fresh.state.spaces.map { it.copy(container = null) })
        assertEquals(fresh.state, old.take(fresh.known, snapshot(records)).state)
        // The one on screen stays who it is until the user leaves it, and only then goes to its workspace.
        val reading = old.selectTab("job").take(fresh.known, snapshot(records)).state
        assertEquals(null to "job", reading.tabs["job"]?.container to reading.selectedTab?.id)
        assertEquals("work", reading.selectTab("t1").take(fresh.known, snapshot(records)).state.tabs["job"]?.container)
        // A container taken off on the computer is taken off here.
        assertEquals(listOf(listOf("e", "job"), listOf("e", "job")), shown(fresh.state.take(fresh.known, snapshot(records + space("B", "b1") + tab("job", "essential" to true, "workspaceUuid" to null))).state))
    }

    @Test
    fun `nothing changes when nothing changed`() {
        assertEquals(synced, synced.takes())
    }

    @Test
    fun `what the phone had stays, after the computer's workspaces`() {
        val own = phone.openTab(Tab("mine", "https://mine.lt/"))
        val state = own.take(Known(), snapshot(computer)).state
        assertEquals(listOf("A", "B", phone.currentSpaceId), state.spaces.map { it.id })
        assertEquals("mine", state.selectedTab?.id)
        assertWhole(state)
        // Renamed, it isn't just the starting one any more.
        val named = phone.editSpace(phone.currentSpaceId) { it.copy(name = "Mano") }
        assertEquals(3, named.take(Known(), snapshot(computer)).state.spaces.size)
    }

    @Test
    fun `an empty answer deletes nothing`() {
        assertEquals(synced, synced.take(first.known, snapshot(emptyMap())).state)
        assertEquals(phone, phone.take(Known(), snapshot(emptyMap())).state)
    }

    @Test
    fun `a new tab goes where it is in Zen, among the phone's own`() {
        val own = synced.openTab(Tab("mine", "https://mine.lt/"), after = "t1")
        val state = own.takes(tab("new", "pinned" to false), space("A", "p1", "F", "split", "t1", "t2", "new"))
        assertEquals(listOf("s1", "s2", "t1", "mine", "t2", "new"), state.currentSpace.tabs)
        val onTop = own.takes(tab("new", "pinned" to false), space("A", "p1", "F", "new", "split", "t1", "t2"))
        assertEquals("new", onTop.currentSpace.tabs.first())
        assertWhole(state)
    }

    @Test
    fun `the order follows the computer only when it changed there`() {
        val sorted = synced.move("t2", Place.Open("A"), 0)
        assertEquals(listOf("t2", "s1", "s2", "t1"), sorted.takes().currentSpace.tabs)
        assertEquals(listOf("t2", "s1", "s2", "t1"), sorted.takes(tab("t1", "pinned" to false, "title" to "x")).currentSpace.tabs)
        assertEquals(listOf("t1", "s1", "s2", "t2"), sorted.takes(space("A", "p1", "F", "t1", "split", "t2")).currentSpace.tabs)
        assertEquals(listOf("B", "A"), synced.takes(layout("B", "A")).spaces.map { it.id })
    }

    @Test
    fun `a tab moves with the computer, and stays where the phone put it otherwise`() {
        val moved = synced.move("t1", Place.Pinned("B"))
        assertEquals(Place.Pinned("B"), moved.takes(tab("t1", "pinned" to false, "title" to "x")).positionOf("t1")?.place)
        val back = moved.takes(tab("t1", "essential" to true, "workspaceUuid" to null))
        assertEquals(Place.Essentials, back.positionOf("t1")?.place)
        assertWhole(back)
        val unpinned = synced.takes(tab("p1", "pinned" to false))
        assertEquals(Place.Open("A"), unpinned.positionOf("p1")?.place)
        assertNull(unpinned.tabs["p1"]?.homeUrl)
    }

    @Test
    fun `an open tab goes where the computer went`() {
        val state = synced.takes(tab("t1", "pinned" to false, "url" to "https://t1.lt/next", "title" to "Next"))
        assertEquals("https://t1.lt/next", state.tabs["t1"]?.url)
        assertEquals("Next", state.tabs["t1"]?.name)
    }

    @Test
    fun `a tab in use is left alone and follows later`() {
        val next = tab("t1", "pinned" to false, "url" to "https://t1.lt/next")
        val shown = synced.selectTab("t1")
        listOf(shown to emptySet(), synced to setOf("t1")).forEach { (state, busy) ->
            val taken = state.take(first.known, snapshot(computer + next)) { it in busy }
            assertEquals("https://t1.lt/", taken.state.tabs["t1"]?.url)
            val later = taken.state.selectTab("t2").take(taken.known, snapshot(computer + next))
            assertEquals("https://t1.lt/next", later.state.tabs["t1"]?.url)
        }
    }

    @Test
    fun `a pinned tab follows its address only from there`() {
        val next = tab("p1", "url" to "https://p1.lt/next")
        assertEquals("https://p1.lt/next", synced.takes(next).tabs["p1"]?.url)
        val away = synced.editTab("p1") { it.at("https://p1.lt/far", "Far") }.takes(next).tabs["p1"]
        assertEquals("https://p1.lt/far", away?.url)
        assertEquals("https://p1.lt/next", away?.homeUrl)
        val taken = synced.selectTab("p1").take(first.known, snapshot(computer + next))
        val later = taken.state.selectTab("t1").take(taken.known, snapshot(computer + next))
        assertEquals("https://p1.lt/next", later.state.tabs["p1"]?.url)
    }

    @Test
    fun `names given on either side stay`() {
        val named =
            synced
                .editTab("t1") { it.copy(label = "Mano") }
                .editSpace("A") { it.copy(name = "Namai") }
                .editFolder("F") { it.copy(name = "Aplankas") }
        val state = named.takes(tab("t1", "pinned" to false, "title" to "x"), space("A", "t1", "t2"), folder("F", "f2", "f1"))
        assertEquals("Mano", state.tabs["t1"]?.name)
        assertEquals("Namai", state.currentSpace.name)
        assertEquals("Aplankas", state.folders["F"]?.name)
        assertEquals(listOf("f2", "f1"), state.folders["F"]?.children)
        assertEquals("Zen", named.takes(tab("t1", "pinned" to false, "staticLabel" to "Zen")).tabs["t1"]?.name)
    }

    @Test
    fun `only what the computer deleted disappears`() {
        val state = synced.takes(deleted = setOf("t1", "F", "f1", "unknown"))
        assertTrue("t1" !in state.tabs && "f1" !in state.tabs)
        // The tab that was only taken out of the folder takes its place.
        assertEquals(listOf("p1", "f2"), state.currentSpace.pinned)
        assertWhole(state)
        assertEquals(synced, synced.take(first.known, snapshot(computer - "t1")).state)
    }

    @Test
    fun `the page on screen doesn't disappear`() {
        val state = synced.selectTab("b1").takes(deleted = setOf("b1", "B"))
        assertEquals("b1", state.selectedTab?.id)
        assertEquals("B", state.currentSpaceId)
        assertWhole(state)
        // Nobody looks at it: the workspace goes with its tab.
        assertEquals(listOf("A"), synced.selectSpace("B").takes(deleted = setOf("b1", "B")).spaces.map { it.id })
        // Moved to another workspace, it is still the one shown.
        val moved = synced.selectTab("t1").takes(tab("t1", "pinned" to false, "workspaceUuid" to "B"))
        assertEquals("B" to "t1", moved.currentSpaceId to moved.selectedTab?.id)
        assertNull(moved.space("A")?.selected)
    }

    @Test
    fun `a deleted workspace stays while the phone has something in it`() {
        val state = synced.openTab(Tab("mine", "https://mine.lt/"), "B", select = false).takes(deleted = setOf("b1", "B"))
        assertEquals(listOf("mine"), state.space("B")?.tabs)
    }

    @Test
    fun `what was closed here stays closed until the computer changes it`() {
        val closed = synced.closing { closeTab("t1").deleteFolder("F") }
        val state = closed.takes()
        assertEquals(closed, state)
        val back = closed.takes(tab("t1", "pinned" to false, "url" to "https://t1.lt/next"))
        assertEquals(listOf("s1", "s2", "t1", "t2"), back.currentSpace.tabs)
        assertEquals(setOf("F", "f1", "f2"), back.closed)
        // Gone from the computer too: nothing to remember.
        assertEquals(setOf("F", "f2"), closed.takes(deleted = setOf("t1", "f1")).closed)
    }

    @Test
    fun `a tab of a workspace deleted here doesn't bring it back`() {
        val closed = synced.closing { deleteSpace("B") }
        val state = closed.takes(tab("b1", "pinned" to false, "workspaceUuid" to "B", "title" to "x"))
        assertEquals(listOf("A"), state.spaces.map { it.id })
        assertEquals(emptySet<String>() to setOf("B", "b1"), state.closed to state.hidden)
        // A new one in it does.
        val new = closed.takes(tab("b2", "pinned" to false, "workspaceUuid" to "B"), space("B", "b2", "b1"))
        assertEquals(listOf("b2"), new.space("B")?.tabs)
        assertWhole(new)
    }

    @Test
    fun `folders put into each other by both sides don't disappear`() {
        val records = computer + folder("G") + space("A", "p1", "F", "G", "split", "t1", "t2")
        val both = synced.take(first.known, snapshot(records))
        assertEquals(listOf("p1", "F", "G"), both.state.currentSpace.pinned)
        val mine = both.state.move("F", Place.InFolder("G"))
        val nested = record("folder", "G", "folderId" to "G", "name" to "G", "workspaceUuid" to "A", "parentFolderId" to "F")
        val state = mine.take(both.known, snapshot(records + nested)).state
        assertEquals(setOf("F", "G"), state.folders.keys)
        assertWhole(state)
    }

    @Test
    fun `the phone's folder and its tabs survive`() {
        val own = synced.addFolder(Folder("mine", "Mano")).move("t1", Place.InFolder("mine"))
        val state = own.takes(tab("t1", "pinned" to false, "title" to "x"), space("A", "F", "p1", "split", "t1", "t2"))
        assertEquals(listOf("t1"), state.folders["mine"]?.children)
        assertEquals(setOf("F", "p1", "mine"), state.currentSpace.pinned.toSet())
        assertWhole(state)
    }

    @Test
    fun `unreadable records change nothing and are remembered`() {
        val taken = synced.take(first.known, snapshot(computer - "t1", unreadable = setOf("t1")))
        assertEquals(synced, taken.state)
        assertEquals(first.known.records.keys, taken.known.records.keys)
    }

    @Test
    fun `broken records are survived`() {
        val state =
            phone.take(
                Known(),
                snapshot(
                    mapOf(
                        tab("lost", "workspaceUuid" to "nowhere"),
                        tab("homeless", "workspaceUuid" to null, "folderId" to "nowhere"),
                        record("folder", "L", "folderId" to "L", "parentFolderId" to "L"),
                        tab("blank", "url" to "about:blank"),
                        space("A", "gone", "homeless"),
                    ),
                ),
            )
        assertEquals(listOf("homeless", "L"), state.state.space("A")?.pinned)
        assertEquals(setOf("homeless"), state.state.tabs.keys)
        assertWhole(state.state)
        // Tabs may come before their workspaces.
        assertEquals(phone, phone.take(Known(), snapshot(mapOf(tab("t")))).state)
    }

    @Test
    fun `signing in again doubles nothing`() {
        val again = synced.selectTab("t1").take(Known(), snapshot(computer))
        assertEquals(synced.selectTab("t1"), again.state)
    }

    @Test
    fun `a tab deleted on the computer while it is in use here goes later`() {
        val gone = snapshot(computer - "b1" - "B", setOf("b1", "B"))
        val shown = synced.selectTab("b1").take(first.known, gone)
        assertTrue("b1" in shown.state.tabs)
        val later = shown.state.selectTab("t1").take(shown.known, gone).state
        assertTrue("b1" !in later.tabs)
        assertEquals(listOf("A"), later.spaces.map { it.id })
    }

    @Test
    fun `an emptied and refilled server doesn't undo what was done here`() {
        val mine = synced.closing { closeTab("t1") }.editTab("t2") { it.copy(label = "Mano") }.editSpace("A") { it.copy(name = "Namai") }
        val emptied = mine.take(first.known, snapshot(emptyMap()))
        assertEquals(mine, emptied.state)
        assertEquals(mine, emptied.state.take(emptied.known, snapshot(computer)).state)
        val hidden = mine.take(first.known, snapshot(computer - "t1", unreadable = setOf("t1")))
        assertEquals(mine, hidden.state.take(hidden.known, snapshot(computer)).state)
    }

    @Test
    fun `a tab closed just before the app was stopped stays closed`() {
        val closed = synced.closing { closeTab("t1") }
        val taken = closed.take(Known(), snapshot(computer))
        // It isn't known what exactly was closed, so nothing is to be deleted there.
        assertEquals(closed.copy(closed = emptySet(), hidden = setOf("t1")), taken.state)
        val back = taken.state.take(taken.known, snapshot(computer + tab("t1", "pinned" to false, "url" to "https://t1.lt/next")))
        assertTrue("t1" in back.state.tabs)
    }

    @Test
    fun `a tab closed here before it could follow the computer stays closed`() {
        val next = snapshot(computer + tab("t1", "pinned" to false, "url" to "https://t1.lt/next"))
        val shown = synced.selectTab("t1").take(first.known, next)
        assertEquals(mapOf("t1" to "https://t1.lt/"), shown.known.late)
        val again = shown.state.take(shown.known, next)
        assertEquals(shown.known.late, again.known.late)
        val closed = again.state.closing { closeTab("t1") }
        assertEquals(closed, closed.take(again.known, next).state)
    }

    @Test
    fun `a tab in use follows even after the computer was out of sight`() {
        val next = tab("t1", "pinned" to false, "url" to "https://t1.lt/next")
        val shown = synced.selectTab("t1").take(first.known, snapshot(computer + next))
        val hidden = shown.state.take(shown.known, snapshot(computer - "t1", unreadable = setOf("t1")))
        val later = hidden.state.selectTab("t2").take(hidden.known, snapshot(computer + next))
        assertEquals("https://t1.lt/next", later.state.tabs["t1"]?.url)
        assertTrue(later.known.late.isEmpty())
    }

    @Test
    fun `a pinned tab in use gets its own address back with the computer`() {
        val away = synced.selectTab("p1").take(first.known, snapshot(computer + tab("p1", "url" to "https://p1.lt/next")))
        assertEquals("https://p1.lt/next", away.state.tabs["p1"]?.homeUrl)
        val back = away.state.take(away.known, snapshot(computer))
        assertEquals("https://p1.lt/", back.state.tabs["p1"]?.homeUrl)
        assertEquals("https://p1.lt/", back.state.tabs["p1"]?.url)
    }

    @Test
    fun `what is in a folder of an unknown workspace waits for it`() {
        val lost = arrayOf(record("folder", "L", "folderId" to "L", "workspaceUuid" to "C"), tab("l", "folderId" to "L", "workspaceUuid" to "C"))
        val before = synced.take(first.known, snapshot(computer + lost))
        assertEquals(synced, before.state)
        val state = before.state.take(before.known, snapshot(computer + lost + space("C", "L"))).state
        assertEquals(listOf("L") to listOf("l"), state.space("C")?.pinned to state.folders["L"]?.children)
        assertWhole(state)
    }

    private fun container(
        id: String,
        name: String,
    ) = record("container", id, "guid" to id, "name" to name, "icon" to "briefcase", "color" to "red")

    @Test
    fun `containers are as on the computer`() {
        val work = Container("work", "Darbas", "briefcase", "red")
        val state = synced.takes(container("work", "Darbas"), tab("t1", "pinned" to false, "containerGuid" to "work"))
        assertEquals(mapOf("work" to work), state.containers)
        assertEquals("work", state.tabs["t1"]?.container)
        assertEquals("Biuras", state.takes(container("work", "Biuras")).containers["work"]?.name)
        // Missing isn't deleted; deleted there, it stays while something here is still in it.
        assertEquals(work, state.takes().containers["work"])
        val gone = state.take(first.known, snapshot(computer + tab("t1", "pinned" to false, "containerGuid" to "work"), setOf("work"))).state
        assertEquals(work, gone.containers["work"])
        assertEquals(emptyMap<String, Container>(), gone.takes(deleted = setOf("work")).containers)
    }

    @Test
    fun `sites forget the user only when the container is deleted where it was`() {
        val used = computer + tab("t1", "pinned" to false, "containerGuid" to "work")
        val had = synced.take(first.known, snapshot(used + container("work", "Darbas")))
        assertEquals(setOf("work"), had.known.containers)
        // Without a word about it, or while something here is in it, nothing is lost.
        val missing = had.state.take(had.known, snapshot(computer))
        assertEquals(emptySet<String>() to setOf("work"), missing.dropped to missing.known.containers)
        val inUse = had.state.take(had.known, snapshot(used, setOf("work")))
        assertEquals(emptySet<String>() to setOf("work"), inUse.dropped to inUse.known.containers)
        val gone = inUse.state.take(inUse.known, snapshot(computer, setOf("work")))
        assertEquals(setOf("work"), gone.dropped)
        assertEquals(emptySet<String>(), gone.known.containers + gone.state.containers.keys)
        // Another account has deleted its own one of the same name.
        val other = had.state.take(had.known.copy(containers = emptySet()), snapshot(computer, setOf("work")))
        assertEquals(emptySet<String>(), other.dropped)
    }

    @Test
    fun `containers of another account are out of sight, except those in use and those that can't be read`() {
        val state = synced.takes(container("work", "Darbas"), container("bank", "Bankas"), container("builtin-2", "Biuras"))

        fun left(
            records: Map<String, JSONObject>,
            unreadable: Set<String> = emptySet(),
        ) = state.replacedBy(snapshot(records, setOf("bank") - unreadable, unreadable)).run {
            assertEquals(emptySet<String>(), dropped)
            this.state.containers.keys
        }
        assertEquals(setOf("bank"), left(computer, unreadable = setOf("bank")))
        assertEquals(setOf("work"), left(computer + container("work", "Darbas")))
        // Zen uses it without there being a record.
        assertEquals(setOf("builtin-2"), left(computer + tab("t1", "containerGuid" to "builtin-2")))
    }

    @Test
    fun `a page in use isn't put into another container`() {
        val moved = tab("t1", "pinned" to false, "containerGuid" to "work")
        assertNull(synced.takes(moved, busy = setOf("t1")).tabs["t1"]?.container)
        assertNull(synced.selectTab("t1").takes(moved).tabs["t1"]?.container)
        assertEquals("work", synced.takes(moved).tabs["t1"]?.container)
    }

    @Test
    fun `endlessly nested folders are flattened`() {
        val nested = (1..5_000).map { record("folder", "N$it", "folderId" to "N$it", "workspaceUuid" to "A", "parentFolderId" to "N${it + 1}") }
        assertWhole(synced.takes(*nested.toTypedArray()))
    }

    @Test
    fun `icons are kept by their short names`() {
        val state = synced.takes(tab("t1", "pinned" to false, "icon" to "data:image/png;base64,AAAA"), tab("t2", "pinned" to false, "icon" to "chrome://x.svg"))
        assertTrue(state.tabs["t1"]?.iconUrl.orEmpty().startsWith("icon:"))
        assertNull(state.tabs["t2"]?.iconUrl)
    }

    @Test
    fun `records are read back as they were`() {
        val file = java.io.File.createTempFile("records", ".json").apply { deleteOnExit() }
        val store = RecordStore(file)
        assertTrue(store.write(Known(first.known.records, mapOf("t1" to "https://t1.lt/"), containers = setOf("work"))))
        assertEquals(mapOf("t1" to "https://t1.lt/") to setOf("work"), store.read().run { late to containers })
        assertEquals(synced, synced.take(store.read(), snapshot(computer)).state)
        file.writeText("{")
        assertTrue(store.read().records.isEmpty())
    }

    @Test
    fun `the first workspace isn't needed even if the phone's language has changed since`() {
        listOf("Home", "Namai").forEach { name ->
            val mine = BrowserState(listOf(Space("M", name, "🏠")), "M")
            assertEquals(name, 2, mine.take(Known(), snapshot(computer)).state.spaces.size)
        }
        val named = BrowserState(listOf(Space("M", "Mano", "🏠")), "M")
        assertEquals(3, named.take(Known(), snapshot(computer)).state.spaces.size)
    }

    @Test
    fun `how a tab is shown on the phone outlives everything from the computer`() {
        val state = synced.editTab("t1") { it.copy(desktop = true) }
        assertEquals(listOf("t1"), state.replacedBy(snapshot(computer)).state.tabs.values.filter { it.desktop }.map { it.id })
        assertTrue(state.takes(tab("t1", "url" to "https://t1.lt/new")).tabs.getValue("t1").desktop)
    }

    @Test
    fun `a lone workspace isn't replaced later`() {
        val mine = BrowserState(listOf(Space("M", "Namai", "🏠")), "M")
        assertEquals(3, mine.take(first.known, snapshot(computer)).state.spaces.size)
    }
}
