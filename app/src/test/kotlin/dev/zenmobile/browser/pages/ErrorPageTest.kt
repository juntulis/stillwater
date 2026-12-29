package dev.zenmobile.browser.pages

import dev.zenmobile.browser.pages.ErrorPage.Reason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mozilla.geckoview.WebRequestError
import java.security.MessageDigest
import java.util.Base64

class ErrorPageTest {
    @Test
    fun `an address can't add anything to the page`() {
        val html = ErrorPage.html("T", "x", "https://a.example/\"><script>alert('1')</script>&", "Retry")
        assertFalse(html.contains("<script"))
        assertTrue(html.contains("href=\"https://a.example/&quot;&gt;&lt;script&gt;alert(&#39;1&#39;)&lt;/script&gt;&amp;\""))
    }

    @Test
    fun `without a label there is no link`() {
        assertTrue(ErrorPage.html("T", "x", "https://a.example/", "Retry").contains("<a href"))
        assertFalse(ErrorPage.html("T", "x", "https://a.example/", null).contains("<a href"))
    }

    @Test
    fun `only the button for an insecure connection may run a script`() {
        val usual = ErrorPage.html("T", "x", "http://a.example/", "Retry")
        assertFalse("script-src" in usual || "<button" in usual)
        val html = ErrorPage.html("T", "x", "http://a.example/", "Retry", "<Open>")
        assertTrue("<button>&lt;Open&gt;</button>" in html)
        val script = html.substringAfter("<script>").substringBefore("</script>")
        assertTrue("reloadWithHttpsOnlyException()" in script)
        val hash = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256").digest(script.toByteArray()))
        assertTrue("default-src 'none'; style-src 'unsafe-inline'; script-src 'sha256-$hash'\"" in html)
    }

    @Test
    fun `an endless address is shown cut but retried whole`() {
        val url = "https://a.example/" + "x".repeat(5000)
        val html = ErrorPage.html("T", "x", url, "Retry")
        assertTrue(html.contains("href=\"$url\""))
        assertFalse(html.contains(">$url"))
    }

    @Test
    fun `errors have understandable reasons`() {
        val network = WebRequestError.ERROR_CATEGORY_NETWORK
        mapOf(
            WebRequestError.ERROR_OFFLINE to Reason.OFFLINE,
            WebRequestError.ERROR_UNKNOWN_HOST to Reason.NOT_FOUND,
            WebRequestError.ERROR_NET_TIMEOUT to Reason.TIMEOUT,
            WebRequestError.ERROR_CONNECTION_REFUSED to Reason.REFUSED,
            WebRequestError.ERROR_SECURITY_BAD_CERT to Reason.INSECURE,
            WebRequestError.ERROR_HTTPS_ONLY to Reason.HTTPS_ONLY,
            WebRequestError.ERROR_LOCAL_NETWORK_ACCESS_DENIED to Reason.LOCAL_NETWORK,
            WebRequestError.ERROR_REDIRECT_LOOP to Reason.OTHER,
        ).forEach { (code, reason) -> assertEquals(reason, ErrorPage.reason(code, network)) }
        assertEquals(
            Reason.DANGEROUS,
            ErrorPage.reason(WebRequestError.ERROR_SAFEBROWSING_PHISHING_URI, WebRequestError.ERROR_CATEGORY_SAFEBROWSING),
        )
    }
}
