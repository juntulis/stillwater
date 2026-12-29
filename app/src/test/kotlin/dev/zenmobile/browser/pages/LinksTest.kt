package dev.zenmobile.browser.pages

import dev.zenmobile.browser.pages.Links.Target
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LinksTest {
    @Test
    fun `web pages open here, app links elsewhere, files nowhere`() {
        mapOf(
            "https://a.example/" to Target.PAGE,
            "HTTP://a.example" to Target.PAGE,
            "about:blank" to Target.PAGE,
            "data:text/html,x" to Target.PAGE,
            "blob:https://a.example/1" to Target.PAGE,
            "/no/scheme" to Target.PAGE,
            "tel:112" to Target.APP,
            "mailto:a@a.example" to Target.APP,
            "market://details?id=a" to Target.APP,
            "intent://x#Intent;scheme=file;end" to Target.APP,
            "file:///sdcard/x" to Target.BLOCKED,
            "FILE:///sdcard/x" to Target.BLOCKED,
            "content://contacts/1" to Target.BLOCKED,
            "jar:file:///x!/y" to Target.BLOCKED,
        ).forEach { (url, target) -> assertEquals(url, target, Links.target(url)) }
    }

    @Test
    fun `the site is where the page really is from`() {
        mapOf(
            "https://a.example/x" to "a.example",
            "https://a.example:8443/x" to "a.example:8443",
            "https://[::1]:80/" to "[::1]:80",
            "https://bank.example@evil.example/" to "evil.example",
            "https://evil.example?@bank.example/" to "evil.example",
            "https://evil.example#@bank.example/" to "evil.example",
            "https://evil.example\\@bank.example/" to "evil.example",
        ).forEach { (url, site) -> assertEquals(url, site, Links.site(url)) }
        listOf("about:blank", "data:text/html,https://a.example/", "https://", "x").forEach { assertNull(it, Links.site(it)) }
    }

    @Test
    fun `an origin is the scheme, the host and the port`() {
        listOf("https://a.example/x?y#z", "HTTPS://user:word@A.example", "https://a.example:443/").forEach { assertEquals(it, "https://a.example", Links.origin(it)) }
        assertEquals("http://a.example", Links.origin("http://a.example:80/"))
        assertEquals("https://a.example:80", Links.origin("https://a.example:80/"))
        assertEquals("https://xn--uolas-2wa16f.lt", Links.origin("https://ąžuolas.lt/"))
        listOf("about:srcdoc", "moz-nullprincipal:{1}", "blob:https://a.example/1", "data:text/html,x", "https://").forEach { assertNull(it, Links.origin(it)) }
    }

    @Test
    fun `names under one belong to its owner`() {
        mapOf(
            "https://a.b.example.com/x" to "example.com",
            "https://example.com:8443/" to "example.com",
            "https://www.Bank.co.uk./" to "bank.co.uk",
            "https://bank.co.uk/" to "bank.co.uk",
            "https://co.uk/" to "co.uk",
            "https://a.b.lt/" to "b.lt",
            "https://localhost/" to "localhost",
            "http://192.168.1.20:8080/" to "192.168.1.20",
            "http://[2001:db8::1]/" to "[2001:db8::1]",
        ).forEach { (url, owner) -> assertEquals(url, owner, Links.owner(url)) }
        assertNull(Links.owner("about:blank"))
    }

    @Test
    fun `a long name still tells whose it is`() {
        assertEquals("a.example", Links.shortened("a.example"))
        val long = "www.bank.example-" + "x".repeat(80) + ".evil.example"
        val shown = Links.shortened(long)
        assertEquals(60, shown.length)
        assertTrue(shown.startsWith("…x") && shown.endsWith("x.evil.example"))
    }

    @Test
    fun `one address written in two ways is the same`() {
        assertTrue(Links.sameAddress("https://ąžuolas.lt", "https://xn--uolas-2wa16f.lt/"))
        assertTrue(Links.sameAddress("HTTPS://A.example/x", "https://user:word@a.example/x"))
        assertTrue(Links.sameAddress("about:blank", "about:blank"))
        assertFalse(Links.sameAddress("https://a.example/x", "https://a.example/X"))
        assertFalse(Links.sameAddress("https://a.example/", "http://a.example/"))
        assertFalse(Links.sameAddress("https://a.example/", "https://a.example:8443/"))
    }

    @Test
    fun `hosts are compared without the rest`() {
        assertTrue(Links.sameHost("https://a.example/x", "http://A.example:8080/y"))
        assertFalse(Links.sameHost("https://a.example/", "https://b.a.example/"))
        assertFalse(Links.sameHost("about:blank", "about:blank"))
    }

    @Test
    fun `a page made for phones has one of the whole site`() {
        assertEquals("https://a.example/x?q#y", Links.withoutMobile("https://m.a.example/x?q#y"))
        assertEquals("https://a.example:8443/", Links.withoutMobile("https://Mobile.a.example:8443/"))
        assertEquals("https://en.a.example/x", Links.withoutMobile("https://en.m.a.example/x"))
        listOf("https://a.example/m.", "https://www.a.example/", "https://am.a.example/", "https://m.example/", "https://m.co.uk/", "http://10.0.0.1/", "https://a。m。example/", "about:blank").forEach { assertNull(it, Links.withoutMobile(it)) }
    }

    @Test
    fun `a password never stays in the address`() {
        assertEquals("https://a.example:81/x?q#y", Links.withoutUser("https://user:word@a.example:81/x?q#y"))
        assertEquals("https://a.example/@x", Links.withoutUser("https://a.example/@x"))
        assertEquals("mailto:a@a.example", Links.withoutUser("mailto:a@a.example"))
    }

    @Test
    fun `other apps never get files, scripts or nested intents`() {
        listOf("tel:112", "market://details?id=a", "https://a.example/", null).forEach { assertTrue("$it", ExternalLink.mayCarry(it)) }
        listOf("file:///x", "FILE:///x", "content://x", "javascript:x", "data:,x", "intent://x", "about:config", "x").forEach {
            assertFalse(it, ExternalLink.mayCarry(it))
        }
    }
}
