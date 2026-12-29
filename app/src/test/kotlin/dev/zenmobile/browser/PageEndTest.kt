package dev.zenmobile.browser

import org.junit.Assert.assertEquals
import org.junit.Test

class PageEndTest {
    private val page = "moz-extension://x/blocked.html"

    @Test
    fun `the site an extension's page was in place of comes back`() {
        assertEquals(PageEnd.Site("https://one.example/"), PageEnd.of(listOf(null, "https://one.example/", "https://two.example/"), onComputer = true))
        assertEquals(PageEnd.Site("https://two.example/"), PageEnd.of(listOf(page, "about:blank", "https://two.example/"), onComputer = false))
    }

    @Test
    fun `without a site a tab closes, unless that would close it on the computer`() {
        assertEquals(PageEnd.Closes, PageEnd.of(listOf(null, null), onComputer = false))
        assertEquals(PageEnd.Stays, PageEnd.of(listOf(null, "about:config"), onComputer = true))
    }
}
