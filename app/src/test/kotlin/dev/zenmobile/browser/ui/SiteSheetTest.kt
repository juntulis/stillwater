package dev.zenmobile.browser.ui

import dev.zenmobile.browser.pages.Connection
import dev.zenmobile.browser.pages.Connection.Safety
import dev.zenmobile.browser.pages.Want
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class SiteSheetTest {
    @Test
    fun `only a safe connection has a lock`() {
        assertSame(Icons.Lock, safetyIcon(Connection(Safety.SECURE)))
        assertSame(Icons.Globe, safetyIcon(null))
        listOf(Safety.WEAK, Safety.NONE, Safety.REFUSED).forEach { assertSame(Icons.Unsafe, safetyIcon(Connection(it))) }
    }

    @Test
    fun `without a connection says whether it is still coming`() {
        assertEquals("Jungiamasi…" to null, safetyText(null, failed = false))
        assertEquals("Puslapis neatsidarė" to null, safetyText(null, failed = true))
    }

    @Test
    fun `the day is the one here`() = assertEquals("2027-02-23", dateText(Instant.parse("2027-02-22T23:13:07Z"), ZoneId.of("Europe/Vilnius")))

    @Test
    fun `a long list of sites is cut`() {
        val many = (1..130).map { "$it.example.org" }
        assertNull(sitesText(emptyList(), "example.org"))
        assertEquals("1.example.org, 2.example.org", sitesText(many.take(2), "example.org"))
        assertEquals("12.example.org", sitesText(many.take(12), "example.org")?.substringAfterLast(", "))
        assertEquals("12.example.org ir dar 118", sitesText(many, "example.org")?.substringAfterLast(", "))
    }

    @Test
    fun `the site the user is at comes first`() {
        val sites = listOf("a.org", "*.b.org", "b.org", "*.c.b.org")
        assertEquals("b.org, a.org, *.b.org, *.c.b.org", sitesText(sites, "b.org"))
        assertEquals("*.b.org, a.org, b.org, *.c.b.org", sitesText(sites, "www.b.org:8443"))
        assertEquals("*.c.b.org, a.org, *.b.org, b.org", sitesText(sites, "x.c.b.org"))
        assertEquals("a.org, *.b.org, b.org, *.c.b.org", sitesText(sites, "[2001:db8::1]"))
    }

    @Test
    fun `only what is remembered has a name`() = Want.entries.forEach { assertEquals(it.name, it.isRemembered, permissionName(it) != null) }
}
