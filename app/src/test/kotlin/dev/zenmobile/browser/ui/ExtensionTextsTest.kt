package dev.zenmobile.browser.ui

import dev.zenmobile.browser.pages.Wants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ExtensionTextsTest {
    private val everywhere = "Pasiekti tavo duomenis visose svetainėse"

    @Test
    fun `any host is all sites, and then others aren't named`() {
        assertEquals(everywhere, siteText("<all_urls>"))
        assertEquals(everywhere, siteText("*://*/*"))
        assertEquals(everywhere, siteText("https://*/*"))
        assertEquals(everywhere, siteText("file:///*".replace("file", "http")))
        assertEquals(listOf(everywhere), siteTexts(listOf("https://example.com/*", "<all_urls>")))
    }

    @Test
    fun `a site and all that belong to it are told apart`() {
        assertEquals("Pasiekti tavo duomenis svetainėje example.com", siteText("https://example.com/*"))
        assertEquals("Pasiekti tavo duomenis svetainėse, priklausančiose example.com", siteText("*://*.example.com/page*"))
    }

    @Test
    fun `what isn't a site has no text`() {
        assertNull(siteText("example.com"))
        assertNull(siteText(""))
    }

    @Test
    fun `one site by two schemes is told once`() = assertEquals(1, siteTexts(listOf("http://example.com/*", "https://example.com/*")).size)

    @Test
    fun `many sites are counted`() {
        val sites = (1..9).map { "https://s$it.example/*" }
        assertEquals(5, siteTexts(sites.take(5)).size)
        val told = siteTexts(sites)
        assertEquals(5, told.size)
        assertEquals("Pasiekti tavo duomenis ir kitose svetainėse (dar 5)", told.last())
    }

    @Test
    fun `sites come first, unknown permissions aren't told and nothing is told twice`() {
        val wants = Wants(permissions = listOf("history", "topSites", "storage", "tabs"), origins = listOf("<all_urls>"))
        assertEquals(listOf(everywhere, "Pasiekti naršymo istoriją", "Pasiekti naršyklės skirtukus"), texts(wants))
    }

    @Test
    fun `a question is never about nothing`() {
        assertEquals(listOf("Pasiekti naršymo istoriją"), askedTexts(Wants(permissions = listOf("history", "storage"))))
        assertEquals(listOf("Naudoti „storage“"), askedTexts(Wants(permissions = listOf("storage"))))
    }
}
