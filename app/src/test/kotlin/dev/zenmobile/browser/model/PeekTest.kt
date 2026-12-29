package dev.zenmobile.browser.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PeekTest {
    private val state =
        BrowserState(listOf(Space("A", "A", container = "work"), Space("B", "B")), "A")
            .openTab(tab("2"))
            .openTab(tab("1"))

    private fun tab(id: String) = Tab(id, "https://$id.lt/")

    private fun peek(
        id: String,
        over: String? = "1",
        container: String? = null,
    ) = Peek(tab(id).copy(container = container), over)

    @Test
    fun `the last one over the tab on screen is seen`() {
        val peeks = listOf(peek("a"), peek("b"), peek("c", over = "2"), peek("d", over = null))
        assertEquals("b", peeks.over("1")?.tab?.id)
        assertEquals("c", peeks.over("2")?.tab?.id)
        assertEquals("d", peeks.over(null)?.tab?.id)
        assertNull(peeks.over("3"))
    }

    @Test
    fun `only the last one from another app leads back to it`() {
        val peeks = listOf(peek("a")).withLittle(tab("b"), "1").withLittle(tab("c"), "2")
        assertEquals(listOf(false, false, true), peeks.map { it.leadsBack })
        assertEquals(listOf(false, true, true), peeks.map { it.little })
    }

    @Test
    fun `what a page reports changes only its own`() {
        val peeks = listOf(peek("a"), peek("b")).edit("b") { it.at("https://new.lt/", "New") }
        assertEquals(listOf("https://a.lt/", "https://new.lt/"), peeks.map { it.tab.url })
        assertEquals("New", peeks.last().tab.title)
    }

    @Test
    fun `Little Zen stays in front when the tab under it goes away, Glance goes with it`() {
        val peeks = listOf(peek("a")).withLittle(tab("b"), "1").withLittle(tab("c"), "3")
        assertEquals(listOf("1", "2", "3"), peeks.following("1", "2").map { it.over })
        assertEquals(listOf("1", null, "3"), peeks.following("1", null).map { it.over })
    }

    @Test
    fun `it becomes a tab next to the page it was over, in its own container`() {
        val opened = state.openPeek(peek("a", container = "bank"))
        assertEquals(listOf("1", "a", "2"), opened.currentSpace.tabs)
        assertEquals("a", opened.selectedTab?.id)
        assertEquals("bank", opened.selectedTab?.container)
        assertNull("none is a container too", state.openPeek(peek("a")).selectedTab?.container)
    }

    @Test
    fun `it can go to another workspace, or stay when that is gone`() {
        val there = state.openPeek(peek("a", container = "work"), "B", after = null)
        assertEquals("B", there.currentSpaceId)
        assertEquals(listOf("a"), there.currentSpace.tabs)
        assertEquals("work", there.selectedTab?.container)
        val here = state.openPeek(peek("a"), "gone", after = null)
        assertEquals("A", here.currentSpaceId)
        assertEquals(listOf("a", "1", "2"), here.currentSpace.tabs)
    }

    @Test
    fun `it can go beside the page it was over`() {
        val beside = state.openPeek(peek("a"), beside = true)
        assertEquals(setOf("1", "a"), beside.splitOf("1")?.tabs?.toSet())
        assertEquals("a", beside.selectedTab?.id)
        assertEquals(setOf("1", "a"), beside.onScreen.toSet())
    }

    @Test
    fun `the computer hears of the tab only where it is now`() {
        val went = Peek(tab("a").copy(unsent = "https://before.lt/"), "1")
        assertNull(state.openPeek(went).selectedTab?.unsent)
    }

    @Test
    fun `pinned tabs, also in folders, and Essentials stay on their site`() {
        val pinned = state.move("1", Place.Pinned("A"))
        assertTrue(pinned.staysOnSite("1"))
        assertFalse(pinned.staysOnSite("2"))
        assertFalse("a page that isn't a tab", pinned.staysOnSite("a"))
        assertTrue(state.move("1", Place.Essentials).staysOnSite("1"))
        assertTrue(pinned.addFolder(Folder("f", "F")).move("1", Place.InFolder("f")).staysOnSite("1"))
    }

    @Test
    fun `only another host on the web is away`() {
        assertTrue(leadsAway("https://a.lt/", "https://b.lt/"))
        assertTrue(leadsAway("https://a.lt/", "https://www.a.lt/"))
        assertTrue(leadsAway("about:blank", "https://a.lt/"))
        assertFalse(leadsAway("https://a.lt/x", "http://A.lt/y"))
        assertFalse(leadsAway("https://a.lt/", "mailto:a@b.lt"))
        assertFalse(leadsAway("about:blank", "about:blank"))
    }
}
