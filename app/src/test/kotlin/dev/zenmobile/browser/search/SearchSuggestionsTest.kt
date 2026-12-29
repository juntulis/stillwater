package dev.zenmobile.browser.search

import dev.zenmobile.browser.AddressInput
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.IOException

class SearchSuggestionsTest {
    private val own = SearchEngine("own", "Sava", "https://a.example/%s", keyword = "s")
    private val engines = SearchEngines().with(own)
    private val asked = mutableListOf<String>()

    private fun read(typed: String) = AddressInput.read(typed, engines)!!

    private fun ask(
        typed: String,
        took: Long = 0,
        answer: () -> String,
    ): List<String> {
        var now = 0L
        val suggestions =
            SearchSuggestions({ now }) {
                asked += it
                now += took
                answer()
            }
        return runBlocking { suggestions.ask(read(typed)) }
    }

    @Test
    fun `the engine that would search is asked`() {
        val answer = { """["zen nar",["zen naršyklė","zen narys"],[],{"x":1}]""" }
        assertEquals(listOf("zen naršyklė", "zen narys"), ask("zen nar", answer = answer))
        ask("@google zen nar", answer = answer)
        assertEquals(listOf("https://ac.duckduckgo.com/ac/?type=list&q=zen%20nar", "https://www.google.com/complete/search?client=firefox&q=zen%20nar"), asked)
    }

    @Test
    fun `nothing like an address is ever sent`() {
        listOf(
            "https://bank.lt/kelias?raktas=1",
            "https://bank.lt/mano failas",
            "http:",
            "bank.lt",
            "bank.lt/kelias",
            "bank.",
            "about:config",
            "localhost",
            "localhost:8080",
            "192.168.1.1",
            "192.168.1",
            "[::1]",
            "vardas@bank.lt",
            "kas yra bank.lt",
            "@google bank.lt/kelias",
            "@google https://bank.lt/kelias",
        ).forEach {
            assertNull(it, SearchSuggestions.addressFor(read(it)))
            assertEquals(it, emptyList<String>(), ask(it) { """["",["a"]]""" })
        }
        assertEquals(emptyList<String>(), asked)
    }

    @Test
    fun `too little, too much and engines without suggestions aren't asked`() {
        listOf("z", "a".repeat(101), "s zen", "@google z").forEach { assertNull(it, SearchSuggestions.addressFor(read(it))) }
    }

    @Test
    fun `failures are silent`() {
        assertEquals(emptyList<String>(), ask("zen") { throw IOException("no network") })
        listOf("", "x", "{}", "[]", """["zen"]""", """["zen",{}]""", """["zen",[null,5,{},[]]]""").forEach { text -> assertEquals(text, emptyList<String>(), ask("zen") { text }) }
        assertEquals(emptyList<String>(), ask("zen") { "[".repeat(60_000) })
        assertEquals(emptyList<String>(), ask("zen", took = 3_001) { """["zen",["zen a"]]""" })
    }

    @Test
    fun `only a few good suggestions are shown`() {
        val answer = """["zen",["Zen"," zen a ","ZEN A","zen.app","https://evil.lt/","a\nb","","${"a".repeat(101)}","b","c","d","e","f"]]"""
        assertEquals(listOf("zen a", "b", "c", "d", "e"), ask("zen") { answer })
    }
}
