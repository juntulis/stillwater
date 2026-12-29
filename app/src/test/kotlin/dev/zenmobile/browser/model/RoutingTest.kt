package dev.zenmobile.browser.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What is expected is taken from Zen's own tests of Space Routing. */
class RoutingTest {
    private val patterns = Patterns()

    private fun matches(
        match: Route.Match,
        reference: String,
        url: String,
    ) = Route("r", reference, "space", match).matches(url, patterns)

    @Test
    fun `contains looks for the text anywhere and in any case`() {
        assertTrue(matches(Route.Match.CONTAINS, "GitHub", "https://github.com"))
        assertTrue(matches(Route.Match.CONTAINS, "/zen", "https://github.com/Zen-browser"))
        assertFalse(matches(Route.Match.CONTAINS, "gitlab", "https://github.com"))
    }

    @Test
    fun `equal is about the whole address, but the protocol, www and the last slash don't matter`() {
        assertTrue(matches(Route.Match.EQUAL, "github.com", "https://www.github.com/"))
        assertTrue(matches(Route.Match.EQUAL, "github.com", "HTTP://GitHub.com"))
        assertTrue(matches(Route.Match.EQUAL, " https://www.github.com/ ", "http://github.com"))
        assertFalse(matches(Route.Match.EQUAL, "github.com", "https://github.com/zen"))
        assertFalse(matches(Route.Match.EQUAL, "github.com", "https://notgithub.com"))
    }

    @Test
    fun `a regular expression is looked for in any case`() {
        assertTrue(matches(Route.Match.REGEX, "^https://.*\\.app$", "https://zen-browser.app"))
        assertTrue(matches(Route.Match.REGEX, "GITHUB\\.com", "https://github.com/zen"))
        assertFalse(matches(Route.Match.REGEX, "^github", "https://github.com"))
    }

    @Test
    fun `a wrong regular expression matches nothing`() {
        assertFalse(matches(Route.Match.REGEX, "([", "https://github.com"))
        assertFalse(Patterns.isValid("(["))
        assertTrue(Patterns.isValid("zen-browser\\.app"))
    }

    @Test
    fun `a regular expression that takes too long is given up, and others go on`() {
        val patterns = Patterns(patienceMs = 100)
        val endless = "(.*a){25}"
        val url = "https://example.com/" + "a".repeat(24) + "/" + "x".repeat(200)
        val start = System.nanoTime()
        repeat(20) { assertFalse(patterns.matches(endless, url)) }
        assertTrue("it isn't tried again", System.nanoTime() - start < 1_500_000_000)
        assertTrue(patterns.matches("example", url))
    }

    @Test
    fun `a blank reference matches nothing`() {
        for (match in Route.Match.entries) for (reference in listOf("", "  ")) assertFalse(matches(match, reference, "https://a.com/  "))
    }

    @Test
    fun `the first rule that matches counts`() {
        val routing = Routing(listOf(Route("1", "zen", "a"), Route("2", "github.com/zen", "b")))
        assertEquals("a", routing.destination("https://github.com/zen", patterns))
        assertEquals("b", Routing(routing.routes.reversed()).destination("https://github.com/zen", patterns))
    }

    @Test
    fun `without a rule only links from other apps go to their default`() {
        val routing = Routing(listOf(Route("1", "github.com", "a")), external = "b")
        assertEquals("a", routing.destination("https://github.com", patterns, fromOutside = true))
        assertEquals("b", routing.destination("https://example.com", patterns, fromOutside = true))
        assertEquals(Routing.RECENT, routing.destination("https://example.com", patterns))
        assertEquals(Routing.LITTLE, Routing().destination("https://example.com", patterns, fromOutside = true))
    }

    @Test
    fun `no rule is about a window that has no address yet`() {
        val routing = Routing(listOf(Route("1", ".*", "a", Route.Match.REGEX), Route("2", "blank", "a")))
        assertEquals(Routing.RECENT, routing.destination("about:blank", patterns))
        assertEquals("a", routing.destination("https://a.com/", patterns))
    }

    @Test
    fun `a rule is changed in its place`() {
        val routing = Routing().with(Route("1", "a")).with(Route("2", "b"))
        assertEquals(listOf("c", "b"), routing.with(Route("1", "c")).routes.map { it.reference })
        assertEquals(listOf("2"), routing.without("1").routes.map { it.id })
    }

    @Test
    fun `it is saved as it was, without blank rules`() {
        val routing = Routing(listOf(Route("1", "a\"b", "s", Route.Match.REGEX), Route("2", "c", Routing.LITTLE, Route.Match.EQUAL)), external = Routing.RECENT)
        assertEquals(routing, Routing.parse(routing.toJson()))
        assertEquals(routing, Routing.parse(routing.with(Route("3", " ")).toJson()))
    }

    @Test
    fun `what can't be read is left out`() {
        assertEquals(Routing(), Routing.parse(""))
        assertEquals(Routing(), Routing.parse("[]"))
        assertEquals(Routing(), Routing.parse("""{"routes":{},"defaultRouteExternal":7}"""))
        val some = """{"routes":[7,{"id":"1","reference":"a","openIn":"s","matchType":"starts-with"},{"id":"2","reference":null,"openIn":"s","matchType":"contains"},{"id":"3","reference":"a","openIn":"s","matchType":"contains"}]}"""
        assertEquals(listOf(Route("3", "a", "s")), Routing.parse(some).routes)
    }

    private val state =
        BrowserState(listOf(Space("s1", "Vienas", container = "c1"), Space("s2", "Du", container = "c2")), "s1")
            .openTab(Tab("t1", "https://a.com/"))
            .openTab(Tab("t2", "https://b.com/"))

    @Test
    fun `a link gets the container of the workspace it goes to, unless the user was somebody else on purpose`() {
        val there = state.space("s2")!!
        assertEquals("c2", state.routedContainer("c1", there))
        assertEquals("c3", state.routedContainer("c3", there))
        assertNull(state.routedContainer(null, there))
    }

    @Test
    fun `an ordinary tab goes elsewhere only for a new address and a workspace that is there`() {
        assertEquals("s2", state.elsewhere("t1", "https://c.com/", "s2")?.id)
        assertNull(state.elsewhere("t1", "https://a.com/", "s2"))
        assertNull(state.elsewhere("t1", "https://c.com/", "s1"))
        assertNull(state.elsewhere("t1", "https://c.com/", "gone"))
        assertNull(state.elsewhere("t1", "https://c.com/", Routing.LITTLE))
        assertNull(state.elsewhere("none", "https://c.com/", "s2"))
        assertNull(state.move("t1", Place.Pinned("s1")).elsewhere("t1", "https://c.com/", "s2"))
    }

    @Test
    fun `in the background the other workspace waits with the new tab`() {
        val opened = state.openTab(Tab("t3", "https://c.com/"), "s2", select = false)
        val later = opened.showIn("t3", "s2", now = false)
        assertEquals("s1", later.currentSpaceId)
        assertEquals("t3", later.space("s2")?.selected)
        assertEquals("s2", opened.showIn("t3", "s2", now = true).currentSpaceId)
        assertEquals("t2", opened.showIn("t3", "s1", now = false).selectedTab?.id)
    }
}
