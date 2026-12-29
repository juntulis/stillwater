package dev.zenmobile.browser.ui

import dev.zenmobile.browser.ui.SavedPages.Completion
import dev.zenmobile.sync.SavedPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SavedPagesTest {
    private fun page(
        url: String,
        title: String = "",
        vararg visits: Long,
    ) = SavedPage(url, url, title, visits.toList())

    private val pages =
        SavedPages(
            bookmarks = listOf(page("https://www.lrt.lt/", "LRT naujienos"), page("https://docs.example/zen", "Žinynas")),
            history =
                listOf(
                    page("https://docs.example/zen", "Zen docs", 5),
                    page("https://news.example/lrt", "Apie LRT", 9),
                    page("https://news.example/old", "Naujienos", 1),
                    page("https://plain.example/a", "", 3),
                ),
        )

    private fun found(
        typed: String,
        except: Set<String> = emptySet(),
        limit: Int = 5,
    ) = pages.matching(typed, except, limit).map { it.url }

    @Test
    fun `every word has to be there, in the name or the address`() {
        assertEquals(listOf("https://www.lrt.lt/"), found("lrt.lt NAUJ"))
        assertEquals(listOf("https://docs.example/zen"), found("zinynas"))
        assertEquals(emptyList<String>(), found("lrt zen"))
        assertEquals(emptyList<String>(), found("  "))
    }

    @Test
    fun `sites that begin so come first, then what was visited last`() {
        assertEquals(listOf("https://www.lrt.lt/", "https://news.example/lrt"), found("lrt"))
        assertEquals(listOf("https://news.example/lrt", "https://docs.example/zen", "https://plain.example/a", "https://news.example/old"), found("example"))
        assertEquals(listOf("https://news.example/lrt"), found("example", limit = 1))
    }

    @Test
    fun `an open tab isn't offered twice`() {
        assertEquals(listOf("https://news.example/lrt"), found("lrt", except = setOf("https://www.lrt.lt/")))
    }

    @Test
    fun `a bookmark that was visited is one page with the bookmark's name`() {
        assertEquals(listOf(SavedPages.Found("https://docs.example/zen", "Žinynas", bookmarked = true)), pages.matching("docs"))
        assertEquals(listOf(SavedPages.Found("https://plain.example/a", "https://plain.example/a", bookmarked = false)), pages.matching("plain"))
    }

    private val day = 86_400_000L

    /** The site that is visited every day, another one that begins the same, and some that hardly are. */
    private val used =
        SavedPages(
            bookmarks = listOf(page("https://marked.example/")),
            history =
                listOf(
                    page("https://www.delfi.lt/", "Delfi", *LongArray(10) { (100 - it) * day }),
                    page("https://www.delfi.lt/sportas/krepsinis", "Krepšinis", 99 * day, 98 * day),
                    page("https://www.delfi.lt/sportas/Futbolas?id=1", "Futbolas", 97 * day),
                    page("http://delfi.lt/", "", 10 * day),
                    page("https://delta.example/", "Delta", 100 * day, 99 * day),
                    page("https://once.example/", "", 1 * day),
                    page("https://twice.example/", "", 2 * day),
                    page("https://shop.example:8080/a", "", 100 * day),
                    page("https://me:secret@private.example/", "", 100 * day, 99 * day, 98 * day),
                ),
        )

    private fun completed(typed: String) = used.complete(typed)?.text

    @Test
    fun `a site is completed as the one that is used most, where it is found`() {
        assertEquals(Completion("delfi.lt/", "https://www.delfi.lt/"), used.complete("del"))
        assertEquals(Completion("DELfi.lt/", "https://www.delfi.lt/"), used.complete("DEL"))
        assertEquals("delta.example/", completed("delt"))
        assertEquals(Completion("www.delfi.lt/", "https://www.delfi.lt/"), used.complete("www.d"))
        assertEquals("https://delfi.lt/", completed("https://d"))
        assertEquals("delfi.lt/", completed("delfi.lt"))
        assertEquals("shop.example:8080/", completed("sh"))
        assertNull(completed("http://d"))
    }

    @Test
    fun `what was hardly used isn't meant, unless it is bookmarked`() {
        assertNull(completed("onc"))
        assertEquals("marked.example/", completed("mark"))
    }

    @Test
    fun `only the beginning of an address is completed`() {
        listOf("", "https://", "www.", "elfi", "del fi", " del", "delfi.lt orai", "lt", "priv", "/", ":").forEach { assertNull(it, completed(it)) }
    }

    @Test
    fun `a name or a password in an address is never offered`() {
        listOf("me", "me:", "me:s", "http://me", "https://me:secret@p", "private").forEach { assertNull(it, completed(it)) }
        assertEquals(listOf("https://private.example/"), used.matching("private").map { it.title })
        // Firefox names a bookmark by its address when the page has no name.
        val marked = SavedPages(listOf(page("http://admin:a@b@192.168.1.1/x@y", "http://admin:a@b@192.168.1.1/x@y")), emptyList())
        assertEquals(listOf("http://192.168.1.1/x@y"), marked.matching("192").map { it.title })
        assertEquals(listOf("192.168.1.1/x@y"), marked.matching("192").map { it.address })
        // Opened, it still signs in.
        assertEquals(listOf("http://admin:a@b@192.168.1.1/x@y"), marked.matching("192").map { it.url })
        assertEquals(emptyList<String>(), marked.matching("a@b").map { it.url })
    }

    @Test
    fun `the whole name of a known site wins over a longer one that is used more`() {
        val shops =
            SavedPages(
                emptyList(),
                listOf(page("https://shop.example.au/", "", 100 * day, 99 * day), page("https://shop.example.au/a", "", 98 * day), page("https://shop.example/", "", 1 * day), page("https://other.example/", "", 100 * day)),
            )
        assertEquals("shop.example.au/", shops.complete("shop.exampl")?.text)
        assertEquals("https://shop.example/", shops.complete("shop.example")?.url)
        assertEquals("https://shop.example/", shops.complete("SHOP.example")?.url)
        assertEquals("shop.example.au/", shops.complete("shop.example.")?.text)
    }

    @Test
    fun `what is typed is offered apart from a completion that opens something else`() {
        fun isAll(typed: String) = used.complete(typed)!!.isAll(typed)
        listOf("www.delfi.lt", "WWW.Delfi.lt/", "https://www.delfi.lt", "www.delfi.lt/sportas/krepsinis", "shop.example:8080", "delta.example", "https://delta.example/").forEach { assertTrue(it, isAll(it)) }
        listOf("delfi.lt", "delfi.lt/", "www.delfi.l", "www.delfi.lt/s", "www.delfi.lt/sportas", "https://www.delfi.lt/sportas", "www.delta.example").forEach { assertFalse(it, isAll(it)) }
    }

    @Test
    fun `two addresses that differ only by www are told apart`() {
        fun offered(typed: String) = used.complete(typed)!!.offeredAs(typed)
        listOf("delfi.lt", "delfi.lt/", "https://delfi.lt/").forEach { assertEquals(it, "www.delfi.lt/", offered(it)) }
        assertEquals("delta.example/", offered("www.delta.example"))
        // Here the text alone tells it.
        assertEquals("delfi.lt/", offered("delf"))
        assertEquals("www.delfi.lt/", offered("www.delfi.lt"))
        assertEquals("delfi.lt/sportas/", offered("delfi.lt/s"))
    }

    @Test
    fun `a path is completed part by part`() {
        assertEquals(Completion("delfi.lt/", "https://www.delfi.lt/"), used.complete("delfi.lt/"))
        assertEquals(Completion("delfi.lt/sportas/", "https://www.delfi.lt/sportas/"), used.complete("delfi.lt/s"))
        assertEquals("delfi.lt/sportas/krepsinis", completed("delfi.lt/sportas/k"))
        assertEquals("delfi.lt/sportas/Futbolas?id=1", completed("delfi.lt/sportas/F"))
        assertNull(completed("delfi.lt/sportas/f"))
        assertEquals(Completion("shop.example:8080/", "https://shop.example:8080/"), used.complete("shop.example:80"))
    }

    @Test
    fun `visits on the phone and on the computer count together`() {
        val both =
            SavedPages(
                emptyList(),
                listOf(page("https://a.example/one", "", 3 * day), page("https://a.example/two", "Two", 2 * day, 1 * day), page("https://a.example/one", "One", 2 * day, 1 * day)),
            )
        assertEquals(listOf("One", "Two"), both.matching("example").map { it.title })
    }

    @Test
    fun `thousands of long addresses are looked through quickly`() {
        val many = SavedPages(emptyList(), List(5000) { page("https://site$it.example/" + "x".repeat(20_000), "Site $it", it * day) })
        val started = System.nanoTime()
        assertEquals("Site 4999", many.matching("site example").first().title)
        assertTrue(System.nanoTime() - started < 5_000_000_000)
        assertEquals("site4999.example/", many.complete("site4999")?.text)
        assertNull(many.complete("site4999.example/x"))
    }
}
