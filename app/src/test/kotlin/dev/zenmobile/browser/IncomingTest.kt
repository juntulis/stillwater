package dev.zenmobile.browser

import dev.zenmobile.browser.search.SearchEngines
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class IncomingTest {
    private val engines = SearchEngines()

    @Test
    fun `the link in a shared text is opened without the sentence around it`() {
        mapOf(
            "https://a.example/x?q=1#y" to "https://a.example/x?q=1#y",
            "Pažiūrėk: https://a.example/x." to "https://a.example/x",
            "Straipsnis\nHTTPS://a.example/x\nhttps://b.example/" to "HTTPS://a.example/x",
            "(žr. https://a.example/x)." to "https://a.example/x",
            "https://a.example/Zen_(naršyklė)" to "https://a.example/Zen_(naršyklė)",
            "„https://a.example/x“, sako" to "https://a.example/x",
            "https:// ir http://a.example/" to "http://a.example/",
        ).forEach { (text, address) -> assertEquals(text, address, Incoming.shared(text, engines)) }
    }

    @Test
    fun `a text without a link is an address or a search`() {
        assertEquals("http://zen-browser.app", Incoming.shared(" zen-browser.app ", engines))
        assertEquals("https://duckduckgo.com/?q=kas%20yra%20zen", Incoming.shared("kas yra zen", engines))
        assertNull(Incoming.shared("  ", engines))
    }

    @Test
    fun `nothing but the web can be opened from outside`() {
        assertNull(Incoming.typed("about:config", engines))
        listOf("javascript:alert(1)", "file:///sdcard/x", "data:text/html,x", "content://x/y").forEach {
            assertEquals(it, "https://duckduckgo.com/", Incoming.typed(it, engines)?.substringBefore('?'))
        }
    }

    @Test
    fun `a long text isn't searched for whole`() {
        assertEquals("https://duckduckgo.com/?q=" + "a".repeat(300), Incoming.shared("a".repeat(5_000), engines))
    }
}
