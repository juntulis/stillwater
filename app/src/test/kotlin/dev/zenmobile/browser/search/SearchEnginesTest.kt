package dev.zenmobile.browser.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchEnginesTest {
    private val start = SearchEngines()
    private val google = start.all.first { it.id == "google" }
    private val wiki = SearchEngine("wiki", "Vikipedija", "https://lt.wikipedia.org/wiki/%s", keyword = "v")

    private fun SearchEngines.ids() = all.map { it.id }

    @Test
    fun `the built-in ones are right`() {
        assertEquals(listOf("duckduckgo", "google", "bing"), start.ids())
        assertEquals("duckduckgo", start.default.id)
        start.all.forEach {
            assertEquals(it.name, emptySet<EngineProblem>(), start.problems(it))
            assertTrue(it.name, it.address.startsWith("https://") && it.suggestions!!.startsWith("https://"))
            assertTrue(it.name, SearchEngine.PLACE in it.suggestions!!)
        }
    }

    @Test
    fun `words are safe in an address`() {
        assertEquals("https://lt.wikipedia.org/wiki/a%2Fb%3F%23%20%C5%BE%26%25s", wiki.search("a/b?# ž&%s"))
        assertNull(wiki.suggest("a"))
        assertEquals("https://ac.duckduckgo.com/ac/?type=list&q=a%20b", start.default.suggest("a b"))
    }

    @Test
    fun `the default one is always there and shown`() {
        val changed = start.with(google.copy(hidden = true)).withDefault("google")
        assertFalse(changed.default.hidden)
        assertEquals(listOf("duckduckgo", "google", "bing"), changed.shown.map { it.id })
        // Hiding it does nothing.
        assertEquals("google", changed.with(google.copy(hidden = true)).shown[1].id)
        val own = start.with(wiki).withDefault("wiki")
        assertEquals("wiki", own.default.id)
        assertEquals("duckduckgo", own.without("wiki").default.id)
        assertEquals("duckduckgo", start.withDefault("nėra").default.id)
    }

    @Test
    fun `engines are added, changed and removed`() {
        val added = start.with(wiki)
        assertEquals(listOf("duckduckgo", "google", "bing", "wiki"), added.ids())
        val changed = added.with(wiki.copy(name = "Wiki"))
        assertEquals(added.ids(), changed.ids())
        assertEquals("Wiki", changed.all.last().name)
        assertEquals(start.ids(), changed.without("wiki").ids())
        // Those the browser comes with can only be hidden.
        assertEquals(start.ids(), start.without("google").ids())
    }

    @Test
    fun `restoring shows the built-in ones and leaves the rest`() {
        val changed =
            start
                .with(google.copy(hidden = true, keyword = "g"))
                .with(wiki.copy(hidden = true))
                .withDefault("bing")
                .restored()
        assertEquals(listOf("duckduckgo", "google", "bing"), changed.shown.map { it.id })
        assertEquals("g", changed.byKeyword("@google")?.keyword)
        assertEquals("bing", changed.default.id)
        assertTrue(changed.all.last().hidden)
    }

    @Test
    fun `a keyword being typed offers engines`() {
        val engines = start.with(google.copy(hidden = true)).with(wiki.copy(keyword = "@viki"))
        assertEquals(listOf("@duckduckgo", "@bing", "@viki"), engines.offered("@").map { it.second })
        assertEquals(listOf("@ddg"), engines.offered(" @DDG ").map { it.second })
        listOf("", "v", "@google", "@ddg zen", "zen @").forEach { assertEquals(it, 0, engines.offered(it).size) }
        assertNull(engines.byKeyword("@google"))
        assertEquals("wiki", engines.byKeyword("@Viki")?.id)
    }

    @Test
    fun `what can't work isn't kept`() {
        val engines = start.with(wiki).with(google.copy(hidden = true))
        val new = SearchEngine("new", "Nauja", "https://a.example/?q=%s")

        fun problems(change: SearchEngine.() -> SearchEngine) = engines.problems(new.change()).toList()
        assertEquals(emptyList<EngineProblem>(), problems { this })
        assertEquals(emptyList<EngineProblem>(), problems { copy(address = "http://nas:8080/%s", keyword = "n") })
        assertEquals(listOf(EngineProblem.NO_NAME), problems { copy(name = " ") })
        assertEquals(listOf(EngineProblem.SAME_NAME), problems { copy(name = "VIKIPEDIJA") })
        assertEquals(listOf(EngineProblem.NO_PLACE), problems { copy(address = "https://a.example/") })
        listOf("ftp://a.example/%s", "javascript:alert('%s')", "https://%s.a.example/", "https://%s", "https://a.example/ %s", "https://bank.lt@a.example/%s", "https:///%s").forEach {
            assertEquals(it, listOf(EngineProblem.NOT_ON_WEB), problems { copy(address = it) })
        }
        assertEquals(listOf(EngineProblem.SPACE_IN_KEYWORD), problems { copy(keyword = "a b") })
        // A hidden engine's too: it may be shown again.
        listOf("V", "@google", "@DDG").forEach { assertEquals(it, listOf(EngineProblem.SAME_KEYWORD), problems { copy(keyword = it) }) }
        assertEquals(setOf(EngineProblem.SAME_KEYWORD), engines.problems(google.copy(keyword = "@google")))
        assertEquals(emptySet<EngineProblem>(), engines.problems(wiki))
    }

    @Test
    fun `an address may be typed without its scheme`() {
        assertEquals("https://a.example/?q=%s", wiki.copy(address = " a.example/?q=%s ").tidy().address)
        assertEquals("https://nas:8080/%s", wiki.copy(address = "nas:8080/%s").tidy().address)
        assertEquals("http://a.example/%s", wiki.copy(address = "http://a.example/%s").tidy().address)
        assertFalse(wiki.copy(address = "javascript:alert('%s')").tidy().onWeb)
        assertEquals("", wiki.copy(address = " ").tidy().address)
        assertEquals("Viki" to "w", wiki.copy(name = " Viki ", keyword = " w ").tidy().run { name to keyword })
    }

    @Test
    fun `everything is kept`() {
        val engines = start.with(wiki).with(google.copy(hidden = true, keyword = "g")).withDefault("wiki")
        val again = SearchEngines.parse(engines.toJson())
        assertEquals(engines.all, again.all)
        assertEquals("wiki", again.default.id)
        // The addresses of the built-in ones aren't, so that a new version can change them.
        assertFalse("google.com" in engines.toJson())
    }

    @Test
    fun `what can't be read is left out`() {
        listOf("", "x", "[]", "{}", """{"default":5,"engines":{}}""").forEach { assertEquals(it, start.all, SearchEngines.parse(it).all) }
        val broken =
            """{"default":"b","engines":[null,1,{"id":"a","name":"A","address":"javascript:%s"},{"id":"b","name":"B","address":"https://b.example/"},
            {"id":"c","name":"","address":"https://c.example/%s"},{"name":"D","address":"https://d.example/%s"},{"id":"e","name":"E","address":"https://e.example/%s"}]}"""
        val read = SearchEngines.parse(broken)
        assertEquals(start.ids() + "e", read.ids())
        assertEquals("duckduckgo", read.default.id)
    }
}
