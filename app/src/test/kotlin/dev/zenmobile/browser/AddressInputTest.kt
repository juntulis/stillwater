package dev.zenmobile.browser

import dev.zenmobile.browser.search.SearchEngine
import dev.zenmobile.browser.search.SearchEngines
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AddressInputTest {
    private val engines = SearchEngines().with(SearchEngine.BUILT_IN[1].copy(keyword = "g")).with(SearchEngine.BUILT_IN[2].copy(hidden = true))

    private fun read(typed: String) = AddressInput.read(typed, engines)

    @Test
    fun `addresses open as addresses`() {
        mapOf(
            " zen-browser.app " to "http://zen-browser.app",
            "https://a.example/x?q=1#y" to "https://a.example/x?q=1#y",
            "HTTP://a.example" to "HTTP://a.example",
            "about:blank" to "about:blank",
            "ąžuolas.lt/kelias" to "http://ąžuolas.lt/kelias",
            "пример.рф" to "http://пример.рф",
            "a.example.:8443/x" to "http://a.example.:8443/x",
            "a.nezinoma/x" to "http://a.nezinoma/x",
            "a.nezinoma:81" to "http://a.nezinoma:81",
            "localhost:8080" to "http://localhost:8080",
            "192.168.1.1" to "http://192.168.1.1",
            "[::1]:8080/x" to "http://[::1]:8080/x",
            "https://a.example/mano failas.pdf?raktas=1" to "https://a.example/mano failas.pdf?raktas=1",
            "https://duckduckgo.com/?q=zen" to "https://duckduckgo.com/?q=zen",
            "https:a.example/x" to "https://a.example/x",
            "nas:8080" to "http://nas:8080",
            "homeassistant:8123/x?y" to "http://homeassistant:8123/x?y",
            "printer.local" to "http://printer.local",
        ).forEach { (typed, uri) -> assertEquals(AddressInput.Typed(uri), read(typed)) }
    }

    @Test
    fun `secrets in an address don't get to a search engine`() {
        mapOf(
            "vardas:slapta@žodis@a.example/x" to "http://vardas:slapta@žodis@a.example/x",
            "vardas:slaptažodis@nas" to "http://vardas:slaptažodis@nas",
            "bank.lt/mano failas?raktas=1" to "http://bank.lt/mano failas?raktas=1",
            "https://a.example/ilgas\n  kelias?raktas=1" to "https://a.example/ilgas  kelias?raktas=1",
            "bank.lt/ilgas\r\nkelias?raktas=1" to "http://bank.lt/ilgaskelias?raktas=1",
        ).forEach { (typed, uri) -> assertEquals(AddressInput.Typed(uri), read(typed)) }
    }

    @Test
    fun `everything else is searched for with the default engine`() {
        listOf("zen naršyklė", "3.14", "kas yra zen.app", "javascript:alert(1)", "file:///sdcard/x", "data:text/html,x", "zen", "about: me", "[abc]", "https://", "http: kas tai", "16:9", "tel:112", "mailto:a@b.lt", "readme.txt", "kas.tai?", "zen.app? kas tai").forEach {
            val meaning = read(it)!!
            assertEquals(it, "duckduckgo", meaning.engine?.id)
            assertEquals(it, meaning.words)
        }
        assertEquals("https://duckduckgo.com/?q=a%26b%20c%2B%25s", read(" a&b c+%s ")?.uri)
        assertEquals("kas yra zen.app", read("kas yra\r\n zen.app")?.words)
        assertEquals("zen.app naršyklė", read("zen.app\nnaršyklė")?.words)
        assertEquals("https://www.google.com/search?q=zen", AddressInput.read("zen", engines.withDefault("google"))?.uri)
    }

    @Test
    fun `a keyword chooses the engine for the words after it`() {
        listOf("@google zen naršyklė", "@Google  zen naršyklė", "g zen naršyklė", " G zen naršyklė ").forEach {
            val meaning = read(it)!!
            assertEquals(it, "google", meaning.engine?.id)
            assertEquals(it, "zen naršyklė", meaning.words)
        }
    }

    @Test
    fun `a keyword that doesn't lead anywhere is just a word`() {
        // Alone, of a hidden engine, unknown, not first, only the beginning of a word.
        listOf("g", "@google ", "@bing zen", "@kita zen", "zen @google", "gerai zen").forEach {
            val meaning = read(it)!!
            assertEquals(it, "duckduckgo", meaning.engine?.id)
            assertEquals(it.trim(), meaning.words)
        }
    }

    @Test
    fun `anything like an address is told from words`() {
        listOf(
            "bank.lt",
            "bank.",
            "bank.lt/x y",
            "https://bank.lt/kelias?raktas=1",
            "https:",
            "kas yra zen.app",
            "192.168.1",
            "vardas@bank.lt",
            "nas:8080",
            "kelias/raktas",
            "nas\\failai",
            "[::1]",
        ).forEach { assertEquals(it, true, AddressInput.looksLikeAddress(it)) }
        listOf("zen", "zen naršyklė", "Kas tai. Ir kodėl", "c++ ir c#", "50% nuo 20").forEach { assertEquals(it, false, AddressInput.looksLikeAddress(it)) }
    }

    @Test
    fun `nothing typed opens nothing`() {
        assertNull(read("  "))
    }

    @Test
    fun `the site shown is where the page really is from`() {
        assertEquals("zen-browser.app", AddressInput.site("https://www.zen-browser.app/download?x=1#top"))
        assertEquals("evil.lt", AddressInput.site("https://bank.lt@evil.lt/"))
        assertEquals("evil.lt", AddressInput.site("https://evil.lt?www.bank.lt/"))
        assertEquals("evil.lt", AddressInput.site("https://evil.lt#bank.lt/"))
        assertEquals("evil.lt", AddressInput.site("https://evil.lt\\@bank.lt/"))
        assertEquals("localhost:8080", AddressInput.site("http://localhost:8080/"))
        assertEquals("about:blank", AddressInput.site("about:blank"))
    }
}
