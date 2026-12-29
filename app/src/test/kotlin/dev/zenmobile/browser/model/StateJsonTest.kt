package dev.zenmobile.browser.model

import dev.zenmobile.browser.theme.SpaceTheme
import dev.zenmobile.browser.theme.ThemeDot
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StateJsonTest {
    private val theme =
        SpaceTheme(
            listOf(
                ThemeDot(242, 155, 187, algorithm = "analogous", primary = true, lightness = 95, x = 282.0, y = 127.5),
                ThemeDot(16, 32, 48, custom = "#102030"),
            ),
            opacity = 0.6,
            texture = 0.25,
            textureType = "denim",
        )

    private val state =
        BrowserState(listOf(Space("A", "Namai", "🏠", theme), Space("B", "Darbas", container = "work")), "A")
            .openTab(Tab("1", "https://1.lt", "Vienas", "https://1.lt/i.png", "Mano", container = "bank"))
            .openTab(Tab("2", "https://2.lt", desktop = true))
            .openTab(Tab("3", "https://3.lt", unsent = "https://3.lt/went"))
            .addFolder(Folder("F", "Aplankas", collapsed = true))
            .move("1", Place.InFolder("F"))
            .move("2", Place.Essentials)
            .selectTab("1")
            .copy(closed = setOf("c"), hidden = setOf("h"), recent = listOf("1", "3"))

    @Test
    fun `everything comes back`() {
        assertEquals(state, StateJson.decode(StateJson.encode(state)))
    }

    @Test
    fun `shared Essentials come back, and an older version had them separate`() {
        val shared = state.keepEssentialsSeparate(false)
        assertEquals(shared, StateJson.decode(StateJson.encode(shared)))
        val old =
            JSONObject(StateJson.encode(shared)).apply {
                remove("separateEssentials")
                remove("recent")
            }
        assertEquals(state.copy(recent = emptyList()), StateJson.decode(old.toString()))
    }

    @Test
    fun `containers come back, and an older version had none`() {
        val full = state.copy(containers = listOf(Container("work", "Darbas", "briefcase", "red"), Container("bank", "Bankas")).associateBy { it.id })
        assertEquals(full, StateJson.decode(StateJson.encode(full)))
        val old = JSONObject(StateJson.encode(full)).apply { remove("containers") }
        assertEquals(state, StateJson.decode(old.toString()))
    }

    @Test
    fun `splits come back with their layout and sizes`() {
        val split =
            listOf("4", "5", "6")
                .fold(state) { all, id -> all.openTab(Tab(id, "https://$id.lt")).splitWith(id, "3") }
                .let { all -> all.editSplit(all.splits.keys.single()) { it.laidOut(Grid.GRID).resizing(it.laidOut(Grid.GRID).gaps().last(), 12.3f) } }
        assertEquals(4, split.onScreen.size)
        assertEquals(split, StateJson.decode(StateJson.encode(split)))
        val old = JSONObject(StateJson.encode(split)).apply { remove("splits") }
        assertEquals(split.copy(splits = emptyMap()), StateJson.decode(old.toString()))
    }

    @Test
    fun `damaged splits are repaired`() {
        val open = listOf("4", "5").fold(state) { all, id -> all.openTab(Tab(id, "https://$id.lt")) }

        fun read(layout: String): Split? {
            val json = JSONObject(StateJson.encode(open)).put("splits", listOf(JSONObject("""{"id":"S","grid":"vsep","layout":$layout}""")))
            return StateJson.decode(json.toString())!!.splits["S"]
        }

        fun line(vararg panes: String) = """{"across":true,"size":100,"panes":[${panes.joinToString()}]}"""
        val four = """{"tab":"4","size":50}"""
        val five = """{"tab":"5","size":50}"""
        val even = Split.of("S", listOf("4", "5"), Grid.ROW)
        assertEquals(even, read(line(four, five)))
        assertEquals(even, read(line(four, five, four)))
        assertEquals(even, read(line(four, """{"tab":"5","size":-3}""")))
        assertEquals(even, read(line(four, """{"tab":"5"}""")))
        assertEquals(even, read(line(four, five, """{"tab":"missing","size":100}""")))
        assertEquals(even, read(line(line(four, five))))
        assertNull(read(line(four)))
        assertNull(read(line()))
        assertNull(read(four))
    }

    @Test
    fun `what an older version remembered as closed only stays hidden`() {
        val old = JSONObject(StateJson.encode(state)).apply { remove("hidden") }
        assertEquals(state.copy(closed = emptySet(), hidden = setOf("c")), StateJson.decode(old.toString()))
    }

    @Test
    fun `unreadable text and newer versions are refused`() {
        assertNull(StateJson.decode(""))
        assertNull(StateJson.decode("{}"))
        assertNull(StateJson.decode(JSONObject(StateJson.encode(state)).put("version", 2).toString()))
        assertNull(StateJson.decode(JSONObject(StateJson.encode(state)).put("spaces", emptyList<Any>()).toString()))
    }

    @Test
    fun `damaged lists are repaired and no tab is lost`() {
        val broken =
            state.copy(
                currentSpaceId = "missing",
                essentials = listOf("2", "missing", "2"),
                // Tab 3 is in no list, folder F is listed twice and holds itself.
                spaces = listOf(Space("A", "A", pinned = listOf("F", "F"), tabs = listOf("2"), selected = "missing"), Space("B", "B")),
                folders = mapOf("F" to Folder("F", "F", children = listOf("1", "F")), "orphan" to Folder("orphan", "")),
            )
        val read = StateJson.decode(StateJson.encode(broken))!!
        assertEquals("A", read.currentSpaceId)
        assertEquals(listOf("2"), read.essentials)
        assertEquals(listOf("F"), read.currentSpace.pinned)
        assertEquals(listOf("1"), read.folders["F"]?.children)
        assertEquals(listOf("3"), read.currentSpace.tabs)
        assertEquals(setOf("F"), read.folders.keys)
        assertNull(read.currentSpace.selected)
    }

    @Test
    fun `a workspace doesn't show an Essential of another container`() {
        val shown = state.copy(spaces = state.spaces.map { it.copy(selected = "2") })
        assertEquals(listOf("2", null), StateJson.decode(StateJson.encode(shown))?.spaces?.map { it.selected })
    }

    @Test
    fun `a malformed theme falls back to its defaults`() {
        assertEquals(SpaceTheme(), SpaceTheme.fromJson(JSONObject("""{"gradientColors":[{"c":"oops"},{"c":[1,2]},7],"opacity":"x"}""")))
        assertEquals(listOf(170, 187, 204), SpaceTheme.hexToRgb("#abc"))
        assertEquals(listOf(170, 187, 204), SpaceTheme.hexToRgb("aabbcc80"))
        assertNull(SpaceTheme.hexToRgb("#zzzzzz"))
    }
}
