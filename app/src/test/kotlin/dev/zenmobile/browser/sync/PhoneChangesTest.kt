package dev.zenmobile.browser.sync

import dev.zenmobile.browser.model.BrowserState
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
import dev.zenmobile.browser.model.editSplit
import dev.zenmobile.browser.model.editTab
import dev.zenmobile.browser.model.move
import dev.zenmobile.browser.model.openTab
import dev.zenmobile.browser.model.remembering
import dev.zenmobile.browser.model.selectTab
import dev.zenmobile.browser.model.splitOf
import dev.zenmobile.browser.model.splitWith
import dev.zenmobile.browser.model.takeOut
import dev.zenmobile.browser.model.unsplit
import dev.zenmobile.sync.Canonical
import dev.zenmobile.sync.ZenSnapshot
import dev.zenmobile.sync.ZenView
import dev.zenmobile.sync.ZenWire
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** What the phone sends, against a server that is only a map. */
class PhoneChangesTest {
    private var openTabs: Boolean? = true
    private var version = 3
    private var splits = true
    private val unreadable = mutableSetOf<String>()
    private val server = linkedMapOf<String, JSONObject>()

    private var known = Known()
    private var phone = BrowserState.initial()

    init {
        computer(
            space("A", "p1", "F", "split", "t1", "t2"),
            space("B", "b1"),
            record("folder", "F", "folderId" to "F", "name" to "Folder", "workspaceUuid" to "A", "children" to JSONArray(listOf("f1"))),
            tab("e", "essential" to true, "pinned" to true, "workspaceUuid" to null),
            tab("p1", "pinned" to true),
            tab("f1", "pinned" to true, "folderId" to "F"),
            tab("t1"),
            tab("t2"),
            tab("s1"),
            tab("s2"),
            tab("b1", "workspaceUuid" to "B"),
            split("split", "s1", "s2"),
        )
        look()
    }

    private fun record(
        kind: String,
        id: String,
        vararg fields: Pair<String, Any?>,
    ) = id to ZenWire.cleartext(id, kind, JSONObject().apply { fields.forEach { (key, value) -> put(key, value ?: JSONObject.NULL) } })

    /** As Zen writes it, with a field this app has never heard of. */
    private fun tab(
        id: String,
        vararg fields: Pair<String, Any?>,
    ) = record(
        "tab",
        id,
        "tabId" to id,
        "url" to "https://$id.lt/",
        "title" to id,
        "icon" to "data:image/png;base64,AAAA",
        "containerGuid" to null,
        "essential" to false,
        "pinned" to false,
        "workspaceUuid" to "A",
        "folderId" to null,
        "staticLabel" to null,
        "hasStaticIcon" to false,
        "defaultContainer" to true,
        "future" to "kept",
        *fields,
    )

    private fun split(
        id: String,
        vararg tabs: String,
    ) = record(
        "split",
        id,
        "splitId" to id,
        "gridType" to "grid",
        "pinned" to false,
        "tabs" to JSONArray(tabs.toList()),
        "workspaceUuid" to "A",
        "folderId" to null,
        "future" to "kept",
    )

    private fun space(
        id: String,
        vararg children: String,
    ) = record("space", id, "uuid" to id, "name" to "Space $id", "children" to JSONArray(children.toList()))

    private fun computer(vararg records: Pair<String, JSONObject>) = server.putAll(records)

    private fun computerCloses(id: String) = server.put(id, ZenWire.tombstone(id))

    private fun view(): ZenView {
        val fresh = server.filterKeys { it !in unreadable }.mapValues { JSONObject(it.value.toString()) }
        val (deleted, live) = fresh.entries.partition { ZenWire.isTombstone(it.value) }
        val snapshot =
            ZenSnapshot(
                live.mapNotNull { ZenWire.decode(it.value) },
                live.associate { it.toPair() },
                deleted.mapTo(mutableSetOf()) { it.key },
                unreadable.toSet(),
                server.keys.associateWith { 1.0 },
                1.0,
            )
        return ZenView(snapshot, openTabs, version, 2)
    }

    private fun look(busy: Set<String> = emptySet()): ZenView {
        val view = view()
        val taken = phone.take(known, view.snapshot) { it in busy }
        phone = taken.state
        known = taken.known
        return view
    }

    private fun changes(view: ZenView): Map<String, JSONObject> {
        val changes = phone.toSend(known, view, splits = splits)
        phone = changes.state
        return changes.records
    }

    /** One round: what comes is taken, what was done here is sent. Returns the ids sent. */
    private fun sync(
        busy: Set<String> = emptySet(),
        answered: Boolean = true,
    ): Set<String> {
        val changes = changes(look(busy))
        known = known.copy(sent = changes)
        server.putAll(changes)
        if (answered) {
            known = known.wrote(changes).copy(sent = emptyMap())
            phone = phone.wrote(changes)
        }
        return changes.keys
    }

    /** What was sent is all there is to say, and coming back it changes nothing here. */
    private fun assertSettled() {
        val before = phone
        assertEquals(emptySet<String>(), sync())
        assertEquals(before, phone)
        assertEquals(phone, StateJson.decode(StateJson.encode(phone)))
    }

    /** As the browser does it: what is gone is remembered. */
    private fun here(change: BrowserState.() -> BrowserState): BrowserState {
        phone = phone.change().remembering(phone)
        return phone
    }

    private fun goes(
        id: String,
        url: String,
        byUser: Boolean = true,
    ) = here { editTab(id) { it.at(url, "At $url", byUser) } }

    private fun data(id: String): JSONObject = server.getValue(id).getJSONObject("data")

    @Test
    fun `nothing is sent when nothing was done`() {
        assertSettled()
    }

    @Test
    fun `a tab closed here closes there, once`() {
        here { closeTab("t1").closeTab("e").closeTab("f1").closeTab("s1") }
        assertEquals(setOf("t1", "e", "f1", "s1", "split"), sync())
        assertTrue(listOf("t1", "e", "f1", "s1", "split").all { ZenWire.isTombstone(server.getValue(it)) })
        assertTrue(phone.closed.isEmpty())
        assertSettled()
    }

    @Test
    fun `a tab that is only missing here closes nothing`() {
        phone = phone.closeTab("t1")
        assertEquals(emptySet<String>(), sync())
        // The app started with nothing, though it knows what the computer had.
        phone = BrowserState.initial()
        assertEquals(emptySet<String>(), sync())
    }

    @Test
    fun `what the computer changed meanwhile isn't closed`() {
        here { closeTab("t1") }
        computer(tab("t1", "url" to "https://t1.lt/new"))
        assertEquals(emptySet<String>(), sync())
        assertEquals("https://t1.lt/new", phone.tabs["t1"]?.url)
        // Nor is anything written about what hasn't been taken over yet.
        val view = look()
        here { closeTab("t2") }
        computer(tab("t2", "title" to "New"))
        assertEquals(setOf("t2"), changes(view).keys)
        assertEquals(emptySet<String>(), changes(view()).keys)
    }

    @Test
    fun `nothing closes there while something can't be read`() {
        here { closeTab("t1").openTab(Tab("n", "https://n.lt/"), "A") }
        unreadable += "t2"
        assertEquals(setOf("n"), sync())
        unreadable.clear()
        assertEquals(setOf("t1"), sync())
    }

    @Test
    fun `a workspace deleted here keeps its tabs there`() {
        here { deleteFolder("F") }
        here { move("t1", Place.Open("B")).deleteSpace("B") }
        assertEquals(setOf("f1"), sync())
        assertSettled()
        assertNull(phone.space("B"))
        // The workspace comes back when it changes there; still nobody has closed its tabs.
        computer(record("space", "B", "uuid" to "B", "name" to "New", "children" to JSONArray(listOf("b1"))))
        assertEquals(emptySet<String>(), sync())
        assertEquals("New", phone.space("B")?.name)
        assertSettled()
        computer(tab("b1", "workspaceUuid" to "B", "title" to "New"))
        assertEquals(emptySet<String>(), sync())
        assertEquals(listOf("b1"), phone.space("B")?.tabs)
    }

    @Test
    fun `a tab that changed there, but has no place here, isn't closed there`() {
        here { closeTab("b1") }
        here { deleteSpace("B") }
        computer(tab("b1", "workspaceUuid" to "B", "title" to "New"))
        assertEquals(emptySet<String>(), sync())
        assertSettled()
    }

    @Test
    fun `what was closed isn't deleted there when it isn't known what it was`() {
        here { closeTab("t1") }
        known = Known()
        assertEquals(emptySet<String>(), sync())
        assertTrue("t1" !in phone.tabs)
        assertSettled()
    }

    @Test
    fun `a new tab goes there with everything Zen needs`() {
        computer(record("container", "work", "guid" to "work", "name" to "Darbas"))
        here { openTab(Tab("n", "https://n.lt/a", "N", container = "work"), "B") }
        assertEquals(setOf("n"), sync())
        val wanted =
            tab(
                "n",
                "url" to "https://n.lt/a",
                "title" to "N",
                "icon" to "",
                "containerGuid" to "work",
                "workspaceUuid" to "B",
                "defaultContainer" to false,
            ).second.apply { getJSONObject("data").remove("future") }
        assertEquals(server.getValue("n").toString(), Canonical.digest(wanted), Canonical.digest(server.getValue("n")))
        assertSettled()
        here { openTab(Tab("m", "https://m.lt/"), "A").move("m", Place.InFolder("F")) }
        assertEquals(setOf("m"), sync())
        assertEquals(listOf("https://m.lt/", "F", "A", true), listOf("title", "folderId", "workspaceUuid", "pinned").map(data("m")::get))
        assertSettled()
        here { copy(separateEssentials = false).openTab(Tab("own", "https://own.lt/", container = "work"), "A").move("own", Place.Essentials) }
        assertEquals(setOf("own"), sync())
        assertEquals(listOf("work", true, true), listOf("containerGuid", "essential", "defaultContainer").map(data("own")::get))
        assertSettled()
    }

    @Test
    fun `a new tab waits for its container`() {
        computer(record("space", "B", "uuid" to "B", "name" to "B", "children" to JSONArray(listOf("b1")), "containerGuid" to "work"))
        here { openTab(Tab("n", "https://n.lt/", container = "work"), "B").openTab(Tab("own", "https://own.lt/", container = "builtin-2"), "B") }
        assertEquals(setOf("own"), sync())
        assertEquals(listOf("builtin-2", false), listOf("containerGuid", "defaultContainer").map(data("own")::get))
        assertSettled()
        val work = record("container", "work", "guid" to "work", "name" to "Darbas")
        computer(work)
        assertEquals(setOf("n"), sync())
        assertEquals(listOf("work", true), listOf("containerGuid", "defaultContainer").map(data("n")::get))
        // One that was deleted there, even one of Firefox's own, isn't there to be used.
        computerCloses("work")
        computerCloses("builtin-2")
        here { openTab(Tab("late", "https://late.lt/", container = "work"), "B").openTab(Tab("later", "https://later.lt/", container = "builtin-2"), "B") }
        assertEquals(emptySet<String>(), sync())
        assertTrue(phone.tabs.keys.containsAll(listOf("late", "later")))
        // Whatever can't be read is still there.
        unreadable += "work"
        computer(work)
        assertEquals(setOf("late"), sync())
    }

    @Test
    fun `tabs the computer has no use or no place for stay here`() {
        here {
            copy(spaces = spaces + Space("mine", "Mano"))
                .openTab(Tab("blank", "about:blank"), "A")
                .openTab(Tab("file", "data:text/html,x"), "A")
                .openTab(Tab("n", "https://n.lt/"), "mine")
                .addFolder(Folder("G", "Mano"))
                .openTab(Tab("g", "https://g.lt/"), "A")
                .move("g", Place.InFolder("G"))
                .move("t1", Place.Open("mine"))
        }
        assertEquals(emptySet<String>(), sync())
        // Nor do those that disappeared there without a word come back.
        server -= "t2"
        assertEquals(emptySet<String>(), sync())
        assertTrue("t2" in phone.tabs)
        val signIn = Tab("signIn", "https://accounts.firefox.com/")
        here { openTab(signIn, "A") }
        val view = look()
        assertEquals(setOf("signIn"), phone.toSend(known, view).records.keys)
        assertEquals(emptySet<String>(), phone.toSend(known, view, except = setOf("signIn")).records.keys)
    }

    @Test
    fun `only where the user went is sent, and nothing the app doesn't know is lost`() {
        goes("t1", "https://t1.lt/ad", byUser = false)
        assertEquals(emptySet<String>(), sync())
        goes("t1", "https://t1.lt/a")
        goes("t1", "https://t1.lt/a?session", byUser = false)
        assertEquals(setOf("t1"), sync())
        assertEquals(listOf("https://t1.lt/a", "https://t1.lt/a", "kept"), listOf("url", "title", "future").map(data("t1")::get))
        assertTrue(data("t1").getString("icon").startsWith("data:"))
        assertSettled()
        goes("t1", "https://other.lt/")
        sync()
        assertEquals("", data("t1").getString("icon"))
        // A refresh by itself, a new title.
        goes("t1", "https://other.lt/2", byUser = false)
        assertEquals(emptySet<String>(), sync())
    }

    @Test
    fun `a computer that stays where it is doesn't start an endless exchange`() {
        val shown = setOf("t1")
        listOf(emptySet(), shown).forEach { busy ->
            goes("t1", "https://t1.lt/a")
            goes("t1", "https://t1.lt/b")
            assertEquals(setOf("t1"), sync(busy))
            goes("t1", "https://t1.lt/c")
            assertEquals(setOf("t1"), sync(busy))
            // Zen has it open: it goes on telling where it is itself.
            computer(tab("t1"))
            assertEquals(emptySet<String>(), sync(busy))
            assertEquals("https://t1.lt/c", phone.tabs["t1"]?.url)
            assertEquals(emptySet<String>(), sync(busy))
            // Gone on there, it is followed, as soon as the tab is free.
            computer(tab("t1", "url" to "https://t1.lt/new"))
            assertEquals(emptySet<String>(), sync(busy))
            assertEquals(emptySet<String>(), sync())
            assertEquals("https://t1.lt/new", phone.tabs["t1"]?.url)
            computer(tab("t1"))
            sync()
            assertEquals("https://t1.lt/", phone.tabs["t1"]?.url)
        }
    }

    @Test
    fun `the user going on in a tab the computer sent elsewhere is sent`() {
        phone = phone.selectTab("t1")
        computer(tab("t1", "url" to "https://t1.lt/computer"))
        assertEquals(emptySet<String>(), sync())
        assertEquals("https://t1.lt/", phone.tabs["t1"]?.url)
        goes("t1", "https://t1.lt/phone")
        assertEquals(setOf("t1"), sync())
        assertEquals("https://t1.lt/phone", data("t1").getString("url"))
        phone = phone.selectTab("t2")
        assertSettled()
        assertEquals("https://t1.lt/phone", phone.tabs["t1"]?.url)
    }

    @Test
    fun `where both went the computer wins, unless the user is still there`() {
        goes("t1", "https://t1.lt/phone")
        goes("t2", "https://t2.lt/phone")
        phone = phone.selectTab("t2")
        computer(tab("t1", "url" to "https://t1.lt/computer"), tab("t2", "url" to "https://t2.lt/computer"))
        assertEquals(emptySet<String>(), sync())
        assertEquals(listOf("https://t1.lt/computer", "https://t2.lt/phone"), listOf("t1", "t2").map { phone.tabs[it]?.url })
        goes("t2", "https://t2.lt/on")
        assertEquals(setOf("t2"), sync())
    }

    @Test
    fun `a tab moves there as here`() {
        fun fields(id: String) = listOf("essential", "pinned", "workspaceUuid", "folderId", "url").map { data(id).get(it) }
        goes("t1", "https://t1.lt/page", byUser = false)
        here { move("t1", Place.Open("B")) }
        assertEquals(setOf("t1"), sync())
        // Where it is matters, not what its page did.
        assertEquals(listOf(false, false, "B", JSONObject.NULL, "https://t1.lt/"), fields("t1"))
        assertSettled()
        here { move("t1", Place.Essentials) }
        sync()
        assertEquals(listOf(true, true, JSONObject.NULL, JSONObject.NULL, "https://t1.lt/page"), fields("t1"))
        assertSettled()
        here { move("t1", Place.InFolder("F")).move("t2", Place.Pinned("A")) }
        assertEquals(setOf("t1", "t2"), sync())
        assertEquals(listOf(false, true, "A", "F", "https://t1.lt/page"), fields("t1"))
        assertEquals(listOf(false, true, "A", JSONObject.NULL, "https://t2.lt/"), fields("t2"))
        assertSettled()
        goes("p1", "https://p1.lt/far")
        assertEquals(emptySet<String>(), sync())
        here { move("p1", Place.Open("A")) }
        sync()
        assertEquals(listOf(false, false, "A", JSONObject.NULL, "https://p1.lt/far"), fields("p1"))
        assertSettled()
    }

    private val BrowserState.split: Split get() = splits.values.single()

    private fun tabsOf(id: String): List<String> = data(id).getJSONArray("tabs").let { list -> (0 until list.length()).map(list::getString) }

    @Test
    fun `nothing about splits is sent until the user wants it`() {
        splits = false
        // As long as the split is there, it says where its tabs are.
        here { move("s1", Place.Open("B")) }
        here { splitWith("t2", "t1") }
        assertEquals(emptySet<String>(), sync())
        assertEquals(emptySet<String>(), sync())
        splits = true
        assertEquals(setOf("split", "s1", phone.split.id), sync())
        assertEquals("B", data("s1").getString("workspaceUuid"))
        assertSettled()
    }

    @Test
    fun `tabs shown side by side here are shown so there`() {
        here { openTab(Tab("n", "https://n.lt/"), "A").splitWith("n", "t1", Side.BOTTOM) }
        val id = phone.split("t1").id
        assertEquals(listOf("n", id), sync().toList())
        val wanted =
            record("split", id, "splitId" to id, "gridType" to "hsep", "pinned" to false, "tabs" to JSONArray(listOf("t1", "n")), "workspaceUuid" to "A", "folderId" to null)
        assertEquals(Canonical.digest(wanted.second), Canonical.digest(server.getValue(id)))
        assertSettled()
        here { move(id, Place.InFolder("F")) }
        val sent = sync()
        val moved = phone.split("t1").id
        assertEquals(listOf(id, "t1", "n", moved), sent.sortedBy { listOf(id, "t1", "n", moved).indexOf(it) })
        assertEquals(listOf(id, moved), listOf(sent.first(), sent.last()))
        assertTrue(ZenWire.isTombstone(server.getValue(id)))
        assertEquals(listOf(true, "A", "F"), listOf("pinned", "workspaceUuid", "folderId").map(data(moved)::get))
        assertEquals(listOf("F", "F"), listOf("t1", "n").map { data(it).getString("folderId") })
        assertSettled()
        here { move(moved, Place.Essentials) }
        sync()
        assertEquals(listOf(true, JSONObject.NULL, JSONObject.NULL), listOf("pinned", "workspaceUuid", "folderId").map(data(phone.split("t1").id)::get))
        assertSettled()
    }

    private fun BrowserState.split(tabId: String): Split = splitOf(tabId)!!

    @Test
    fun `a split changed here changes there, and nothing the app doesn't know is lost`() {
        here { splitWith("t1", "s2", Side.TOP) }
        assertEquals(setOf("split"), sync())
        assertEquals(listOf("s1", "s2", "t1"), tabsOf("split"))
        assertEquals(listOf("kept", "grid"), listOf("future", "gridType").map(data("split")::get))
        assertSettled()
        here { editSplit("split") { it.laidOut(Grid.ROW) } }
        assertEquals(setOf("split"), sync())
        assertEquals("vsep", data("split").get("gridType"))
        assertSettled()
        here { closeTab("s1") }
        assertEquals(listOf("s1", "split"), sync().toList())
        assertEquals(listOf("s2", "t1"), tabsOf("split"))
        assertSettled()
        here { takeOut("t1") }
        assertEquals(setOf("split"), sync())
        assertTrue(ZenWire.isTombstone(server.getValue("split")) && phone.closed.isEmpty())
        assertSettled()
    }

    @Test
    fun `sizes and order stay here, as between two computers`() {
        here { editSplit("split") { it.shifting("s1", 1) }.editSplit("split") { it.resizing(it.gaps().single(), 10f) } }
        val mine = phone.split
        assertEquals(listOf("s2", "s1"), mine.tabs)
        assertEquals(emptySet<String>(), sync())
        here { splitWith("t1", "s1", whole = true) }
        assertEquals(setOf("split"), sync())
        assertEquals(listOf("s1", "s2", "t1"), tabsOf("split"))
        assertEquals(listOf("s2", "s1", "t1"), phone.split.tabs)
        assertSettled()
    }

    @Test
    fun `a tab goes elsewhere from a split there as here, however it got out here`() {
        here { splitWith("t1", "s2") }
        sync()
        // First out, and only then elsewhere, before the computer knows of either.
        here { takeOut("s1") }
        here { move("s1", Place.Pinned("B")) }
        val sent = sync()
        val new = phone.split.id
        assertEquals(setOf("split", "s1", new), sent)
        assertEquals(listOf("s2", "t1"), tabsOf(new))
        assertEquals(listOf<Any>("B", true), listOf("workspaceUuid", "pinned").map(data("s1")::get))
        assertSettled()
        // Out of one, into another.
        here { splitWith("t2", "t1") }
        sync()
        here { openTab(Tab("n", "https://n.lt/"), "A").splitWith("t1", "n") }
        val both = sync()
        assertEquals(setOf(new, "n") + phone.splits.keys, both)
        assertEquals(setOf(setOf("s2", "t2"), setOf("n", "t1")), phone.splits.keys.map { tabsOf(it).toSet() }.toSet())
        assertSettled()
    }

    @Test
    fun `while something can't be read, what a split has stays in it`() {
        here { move("s1", Place.Open("B")) }
        here { splitWith("t1", "s2") }
        unreadable += "t2"
        assertEquals(emptySet<String>(), sync())
        unreadable.clear()
        assertEquals(setOf("split", "s1", phone.split.id), sync())
        assertSettled()
    }

    @Test
    fun `a split waits for its tabs, and for a place the computer has`() {
        here { openTab(Tab("blank", "about:blank"), "A").splitWith("blank", "t1") }
        assertEquals(emptySet<String>(), sync())
        goes("blank", "https://blank.lt/")
        assertEquals(listOf("blank", phone.split("t1").id), sync().toList())
        assertSettled()
        // The computer has no such workspace yet: there everything stays as it is.
        here { copy(spaces = spaces + Space("mine", "Mano")).move("split", Place.Open("mine")) }
        assertEquals(emptySet<String>(), sync())
        assertEquals("split", phone.split("s1").id)
        here { move("s1", Place.Open("A")) }
        assertEquals(setOf("split"), sync())
        assertTrue(ZenWire.isTombstone(server.getValue("split")))
    }

    @Test
    fun `a tab that this app doesn't show stays in the computer's split`() {
        computer(tab("blank", "url" to "about:blank"), split("split", "s1", "blank", "s2"))
        assertEquals(emptySet<String>(), sync())
        assertEquals(listOf("s1", "s2"), phone.split.tabs)
        here { splitWith("t1", "s1") }
        assertEquals(setOf("split"), sync())
        assertEquals(listOf("s1", "blank", "s2", "t1"), tabsOf("split"))
        // There is no room there for one more.
        here { splitWith("t2", "s1") }
        assertEquals(emptySet<String>(), sync())
    }

    @Test
    fun `tabs side by side there aren't taken apart while they can't be so in their new place`() {
        computer(tab("p2", "pinned" to true), split("pins", "p1", "p2").let { (id, record) -> id to record.apply { getJSONObject("data").put("pinned", true) } })
        sync()
        val pins = phone.split("p1").id
        here { move(pins, Place.Open("A")) }
        openTabs = false
        assertEquals(emptySet<String>(), sync())
        assertEquals("pins", phone.split("p1").id)
        openTabs = true
        val sent = sync()
        assertEquals(setOf("pins", "p1", "p2", phone.split("p1").id), sent)
        assertSettled()
        // The new one was already on its way when the computer stopped syncing ordinary tabs.
        here { move(phone.split("p1").id, Place.Pinned("A")) }
        val old = phone.split("p1").id
        changes(look())
        assertTrue(old != phone.split("p1").id && old in phone.closed)
        openTabs = false
        assertEquals(emptySet<String>(), sync())
        openTabs = true
        assertEquals(setOf(old, "p1", "p2", phone.split("p1").id), sync())
        assertSettled()
        // A page that has no address yet.
        here { openTab(Tab("blank", "about:blank"), "A").splitWith("blank", "s1").move("split", Place.Pinned("A")) }
        assertEquals(emptySet<String>(), sync())
        goes("blank", "https://blank.lt/")
        val all = sync()
        assertEquals(setOf("split", "s1", "s2", "blank", phone.split("s1").id), all)
        assertSettled()
        // Taken apart by the user it is so there too, whatever else waits.
        here { openTab(Tab("empty", "about:blank"), "A").splitWith("t2", "t1") }
        sync()
        val two = phone.split("t1").id
        here { takeOut("t1").splitWith("empty", "t1") }
        assertEquals(setOf(two), sync())
        assertTrue(ZenWire.isTombstone(server.getValue(two)))
    }

    @Test
    fun `a tab the computer brings back is again in its split`() {
        here { closeTab("s2") }
        assertEquals(setOf("s2", "split"), phone.closed)
        computer(tab("s2", "url" to "https://s2.lt/new"))
        assertEquals(emptySet<String>(), sync())
        assertEquals(listOf("s1", "s2"), phone.split.tabs)
        assertSettled()
        // But not when the other one is somewhere else by now.
        here { closeTab("s2").splitWith("t1", "s1") }
        computer(tab("s2", "url" to "https://s2.lt/newer"))
        assertTrue("split" in sync())
        assertEquals(listOf("s1", "t1"), phone.split.tabs.sorted())
        assertTrue("s2" in phone.tabs)
        sync()
        assertSettled()
        // Put beside another tab there, it was changed there.
        here { closeTab("t2") }
        computer(split("pair", "t2", "s2"))
        assertEquals(emptySet<String>(), sync())
        assertEquals(listOf("t2", "s2"), phone.split("t2").tabs)
        assertSettled()
    }

    @Test
    fun `a split there goes on with the tabs that this app doesn't show`() {
        // One is an empty page, and of the other the computer doesn't tell at all.
        computer(tab("blank", "url" to "about:blank"), split("split", "s1", "blank", "s2", "untold"))
        assertEquals(emptySet<String>(), sync())
        here { closeTab("s1") }
        assertEquals(listOf("s1", "split"), sync().toList())
        assertEquals(listOf("blank", "s2", "untold"), tabsOf("split"))
        assertEquals("kept", data("split").get("future"))
        assertSettled()
        // As soon as they can be shown, they are.
        computer(tab("blank", "url" to "https://blank.lt/"))
        assertEquals(emptySet<String>(), sync())
        assertEquals(listOf("blank", "s2"), phone.split.tabs)
        assertSettled()
        here { unsplit("split") }
        assertEquals(setOf("split"), sync())
        assertTrue(ZenWire.isTombstone(server.getValue("split")))
        assertSettled()
        computer(tab("empty", "url" to "about:blank"), split("half", "t1", "empty"))
        assertEquals(emptySet<String>(), sync())
        assertSettled()
        here { move("t1", Place.Open("B")) }
        assertEquals(setOf("half", "t1"), sync())
        assertSettled()
    }

    @Test
    fun `a page the computer closed isn't put back into its split`() {
        // Its split still has it there: the computer will say more later.
        computer(split("split", "s1", "s2", "t1"))
        sync()
        computerCloses("s2")
        assertEquals(emptySet<String>(), sync())
        here { splitWith("t2", "s1") }
        assertEquals(setOf("split"), sync())
        assertEquals(listOf("s1", "t1", "t2"), tabsOf("split"))
        assertSettled()
        computer(tab("blank", "url" to "about:blank"), split("split", "s1", "blank", "t1"))
        sync()
        computerCloses("t1")
        here { closeTab("s1") }
        assertEquals(setOf("s1", "split"), sync())
        assertTrue(ZenWire.isTombstone(server.getValue("split")))
        assertSettled()
    }

    @Test
    fun `a tab moved here and put beside another one there is where the computer has it`() {
        here { move("t1", Place.Open("B")) }
        computer(split("pair", "t1", "t2"))
        assertEquals(emptySet<String>(), sync())
        assertEquals(listOf("t1", "t2"), phone.split("t1").tabs)
        assertEquals(Place.Open("A"), phone.positionOf("t1")?.place)
        assertSettled()
    }

    @Test
    fun `a split laid out anew with one more tab is a new one there`() {
        here { splitWith("t1", "s1").editSplit("split") { it.laidOut(Grid.COLUMN) } }
        val sent = sync().toList()
        assertEquals(listOf("split", phone.split.id), sent)
        assertEquals("hsep", data(phone.split.id).get("gridType"))
        assertSettled()
        // With one less Zen does as told.
        val id = phone.split.id
        here { takeOut("t1").editSplit(id) { it.laidOut(Grid.ROW) } }
        assertEquals(setOf(id), sync())
        assertSettled()
    }

    @Test
    fun `asking what would be sent changes nothing, and a split is sent whole`() {
        val before = here { (1..30).fold(this) { state, n -> state.openTab(Tab("n$n", "https://n$n.lt/"), "A") }.move("split", Place.Pinned("A")).closeTab("t1") }
        val view = look()
        val changes = phone.toSend(known, view, splits = true)
        assertEquals("split", phone.split.id)
        val new = changes.state.split.id
        assertEquals(listOf("split", "s1", "s2", new), changes.records.keys.take(changes.together))
        assertEquals("t1", changes.records.keys.elementAt(changes.together))
        assertEquals(before, phone)
        assertEquals(0, phone.toSend(known, view).together)
    }

    @Test
    fun `what the computer did with a split meanwhile isn't undone`() {
        here { takeOut("s2") }
        computer(split("split", "s1", "s2", "t1"))
        assertEquals(emptySet<String>(), sync())
        assertEquals(listOf("s1", "s2", "t1"), phone.split.tabs)
        // Both put a tab elsewhere: the computer's split has it, and the rest here is no split.
        here { splitWith("b1", "t2") }
        computer(split("other", "s1", "t2"), split("split", "s2", "t1"))
        assertEquals(setOf("b1"), sync())
        assertEquals(setOf(listOf("s1", "t2"), listOf("s2", "t1")), phone.splits.values.map { it.tabs }.toSet())
        assertSettled()
        computerCloses("other")
        here { splitWith("t2", "s2") }
        assertEquals(setOf("split"), sync())
        assertSettled()
    }

    @Test
    fun `a tab the computer puts into a split brings back none that the user took out of it`() {
        computer(split("split", "s1", "s2", "t1"))
        sync()
        here { move("s2", Place.Open("B")).splitWith("s2", "b1") }
        computer(split("split", "s1", "s2", "t1", "t2"))
        sync()
        assertEquals(setOf(listOf("s1", "t1", "t2"), listOf("b1", "s2")), phone.splits.values.map { it.tabs }.toSet())
        assertEquals(Place.Open("B"), phone.positionOf("s2")?.place)
        assertEquals(phone.splits.values.map { it.tabs }.toSet(), phone.splits.keys.map(::tabsOf).toSet())
        assertSettled()
        val id = phone.split("s1").id
        here { closeTab("s1") }
        computer(tab("t3"), split(id, "s1", "t1", "t2", "t3"))
        assertEquals(setOf("s1", id), sync())
        assertTrue(ZenWire.isTombstone(server.getValue("s1")) && "s1" !in phone.tabs)
        assertEquals(listOf("t1", "t2", "t3"), phone.split("t1").tabs)
        assertSettled()
        // Nor when nothing but it was left of the split here.
        val two = phone.split("s2").id
        here { closeTab("s2") }
        computer(tab("b2", "workspaceUuid" to "B"), split(two, "b1", "s2", "b2").also { (_, record) -> record.getJSONObject("data").put("workspaceUuid", "B") })
        assertEquals(setOf("s2", two), sync())
        assertEquals(listOf("b1", "b2"), phone.split("b1").tabs)
        assertSettled()
    }

    @Test
    fun `a split there keeps its tabs until all of them can go where they are here`() {
        computer(split("split", "s1", "s2", "t1", "t2"))
        sync()
        here { openTab(Tab("blank", "about:blank"), "A").splitWith("t1", "blank").splitWith("t2", "blank") }
        assertEquals(emptySet<String>(), sync())
        assertEquals("split", phone.split("s1").id)
        goes("blank", "https://blank.lt/")
        sync()
        assertEquals(setOf(setOf("s1", "s2"), setOf("blank", "t1", "t2")), phone.splits.keys.map { tabsOf(it).toSet() }.toSet())
        assertSettled()
    }

    @Test
    fun `a split with a tab that this app doesn't show gets more tabs first, and is laid out anew then`() {
        computer(tab("blank", "url" to "about:blank"), split("split", "s1", "blank", "s2"))
        sync()
        here { splitWith("t1", "s1").editSplit("split") { it.laidOut(Grid.COLUMN) } }
        assertEquals(setOf("split"), sync())
        assertEquals(listOf("s1", "blank", "s2", "t1"), tabsOf("split"))
        assertEquals("grid", data("split").get("gridType"))
        assertEquals(setOf("split"), sync())
        assertEquals("hsep", data("split").get("gridType"))
        assertEquals(listOf("s1", "blank", "s2", "t1"), tabsOf("split"))
        assertSettled()
    }

    @Test
    fun `a page closed there but still on screen here isn't sent back`() {
        phone = phone.selectTab("s1")
        computerCloses("s2")
        assertEquals(emptySet<String>(), sync())
        assertEquals("split", phone.split.id)
        computerCloses("split")
        assertEquals(emptySet<String>(), sync())
        assertEquals(listOf("s1", "s2"), phone.split.tabs)
        here { splitWith("t1", "s1") }
        assertEquals(emptySet<String>(), sync())
        phone = phone.selectTab("t2")
        assertEquals(emptySet<String>(), sync())
        assertTrue("s2" !in phone.tabs)
    }

    @Test
    fun `a split goes on without a page closed there, even while that is on screen here`() {
        phone = phone.selectTab("s1")
        computerCloses("s2")
        computer(split("split", "s1", "t1"))
        assertEquals(emptySet<String>(), sync())
        assertEquals(listOf("s1", "s2", "t1"), phone.split.tabs)
        here { splitWith("t2", "s1", whole = true) }
        assertEquals(setOf("split"), sync())
        assertEquals(listOf("s1", "t1", "t2"), tabsOf("split"))
    }

    @Test
    fun `a split the computer has just changed isn't given up here before that is taken over`() {
        look()
        here { move("split", Place.Pinned("A")) }
        computer(split("split", "s1", "s2", "t1"))
        assertEquals(emptySet<String>(), changes(view()).keys - setOf("s1", "s2"))
        assertEquals("split", phone.split.id)
    }

    @Test
    fun `an answer about a split that got lost is understood later`() {
        here { splitWith("t1", "s1") }
        assertEquals(setOf("split"), sync(answered = false))
        val file = File.createTempFile("records", ".json").apply { deleteOnExit() }
        assertTrue(RecordStore(file).write(known))
        known = RecordStore(file).read()
        assertSettled()
        assertEquals(listOf("s1", "s2", "t1"), phone.split.tabs)
        // This one didn't arrive.
        here { takeOut("t1") }
        known = known.copy(sent = changes(look()))
        assertEquals(setOf("split"), sync())
        assertEquals(listOf("s1", "s2"), phone.split.tabs)
        assertSettled()
    }

    @Test
    fun `what will be shown side by side is told by names`() {
        here { splitWith("t1", "s1").openTab(Tab("n", "https://n.lt/"), "A").splitWith("n", "t2") }
        val view = look()
        val plan = SendingPlan.of(changes(view), view.snapshot)
        assertEquals(setOf("s1 | s2 | t1", "t2 | https://n.lt/"), plan.split.toSet())
        assertEquals(emptyList<String>(), plan.parted + plan.changed)
        here { unsplit("split") }
        assertEquals(listOf("s1 | s2"), SendingPlan.of(changes(view), view.snapshot).parted)
    }

    @Test
    fun `a name given here is given there`() {
        here { editTab("t1") { it.copy(label = "Mano") }.editTab("p1") { it.copy(homeUrl = "https://p1.lt/home") } }
        assertEquals(setOf("t1", "p1"), sync())
        assertEquals("Mano", data("t1").getString("staticLabel"))
        assertEquals("https://p1.lt/home", data("p1").getString("url"))
        assertSettled()
        here { editTab("t1") { it.copy(label = null) } }
        assertEquals(setOf("t1"), sync())
        assertTrue(data("t1").isNull("staticLabel"))
    }

    @Test
    fun `an icon chosen by the user stays`() {
        computer(tab("p1", "pinned" to true, "hasStaticIcon" to true))
        sync()
        here { editTab("p1") { it.copy(homeUrl = "https://other.lt/") } }
        sync()
        assertTrue(data("p1").getString("icon").startsWith("data:"))
    }

    @Test
    fun `ordinary tabs are sent only if the computer syncs them, and nothing in a newer format`() {
        here { closeTab("t1").closeTab("p1").openTab(Tab("n", "https://n.lt/"), "A").move("t2", Place.Pinned("A")) }
        openTabs = false
        val view = look()
        assertEquals(setOf("p1"), changes(view).keys)
        openTabs = null
        val silent = look()
        assertEquals(setOf("p1"), changes(silent).keys)
        assertEquals(setOf("t1", "p1", "n", "t2"), phone.toSend(known, silent, openTabs = true).records.keys)
        openTabs = true
        version = 4
        assertEquals(emptySet<String>(), changes(look()).keys)
    }

    @Test
    fun `an answer that got lost is understood later`() {
        goes("t1", "https://t1.lt/a")
        here { closeTab("t2").openTab(Tab("n", "https://n.lt/"), "A") }
        assertEquals(setOf("t1", "t2", "n"), sync(answered = false))
        val file = File.createTempFile("records", ".json").apply { deleteOnExit() }
        assertTrue(RecordStore(file).write(known))
        known = RecordStore(file).read()
        goes("t1", "https://t1.lt/b")
        assertEquals(setOf("t1"), sync())
        assertEquals("https://t1.lt/b", phone.tabs["t1"]?.url)
        assertTrue(phone.closed.isEmpty() && "n" in phone.tabs)
        // The computer is still where it was, and that is no news.
        assertTrue(RecordStore(file).write(known))
        known = RecordStore(file).read()
        computer(tab("t1"))
        assertEquals(emptySet<String>(), sync())
        assertEquals("https://t1.lt/b", phone.tabs["t1"]?.url)
    }

    @Test
    fun `where the user went is sent, not where the page went on to by itself`() {
        goes("t1", "https://t1.lt/page")
        // The app was stopped before it could be sent, and now the site wants the user to sign in.
        phone = StateJson.decode(StateJson.encode(phone))!!
        goes("t1", "https://t1.lt/login", byUser = false)
        assertEquals(setOf("t1"), sync())
        assertEquals("https://t1.lt/page", data("t1").getString("url"))
        assertEquals("https://t1.lt/login", phone.tabs["t1"]?.url)
        assertSettled()
        // Sent back to where the computer is: there is nothing to say.
        goes("t2", "https://t2.lt/page")
        goes("t2", "https://t2.lt/", byUser = false)
        assertEquals(emptySet<String>(), sync())
        assertSettled()
    }

    @Test
    fun `what the computer added to what the phone sent isn't taken for going elsewhere`() {
        goes("t1", "https://t1.lt/a")
        here { move("t2", Place.Open("B")) }
        sync(answered = false)
        goes("t1", "https://t1.lt/b")
        computer(tab("t1", "url" to "https://t1.lt/a", "title" to "A"), tab("t2", "workspaceUuid" to "B", "title" to "New"))
        assertEquals(setOf("t1"), sync())
        assertEquals("https://t1.lt/b", phone.tabs["t1"]?.url)
        // Not arrived, and changed there: the move is still to be sent.
        here { move("t2", Place.Pinned("A")) }
        known = known.copy(sent = changes(look()))
        computer(tab("t2", "workspaceUuid" to "B", "title" to "Newer"))
        assertEquals(setOf("t2"), sync())
        assertEquals(Place.Pinned("A"), phone.positionOf("t2")?.place)
    }

    @Test
    fun `however far the user goes, the computer waking up where it was changes nothing`() {
        repeat(50) {
            goes("t1", "https://t1.lt/$it")
            assertEquals(setOf("t1"), sync())
        }
        assertTrue(known.over.getValue("t1").size <= 20)
        computer(tab("t1"))
        assertEquals(emptySet<String>(), sync())
        assertEquals("https://t1.lt/49", phone.tabs["t1"]?.url)
    }

    @Test
    fun `what didn't get there is sent again`() {
        here { closeTab("t1") }
        known = known.copy(sent = changes(look()))
        assertEquals(setOf("t1"), sync())
        assertTrue(known.sent.isEmpty())
    }

    @Test
    fun `a tab closed on both sides needs no words`() {
        here { closeTab("t1") }
        computerCloses("t1")
        assertEquals(emptySet<String>(), sync())
        assertTrue(phone.closed.isEmpty())
    }

    @Test
    fun `the phone can forget what the computer doesn't have`() {
        here { closeTab("t1").openTab(Tab("n", "https://n.lt/"), "A").move("t2", Place.Pinned("B")).addFolder(Folder("G", "Mano")) }
        here { selectTab("p1") }
        val view = look()
        val plan = SendingPlan.of(changes(view), view.snapshot)
        assertEquals(SendingPlan(closed = listOf("t1"), opened = listOf("https://n.lt/"), changed = listOf("t2")), plan)
        val taken = phone.replacedBy(view.snapshot)
        phone = taken.state
        known = taken.known
        assertEquals(setOf("e", "p1", "f1", "t1", "t2", "s1", "s2", "b1"), phone.tabs.keys)
        assertEquals(setOf("F"), phone.folders.keys)
        assertEquals("p1", phone.selectedTab?.id)
        assertSettled()
    }
}
