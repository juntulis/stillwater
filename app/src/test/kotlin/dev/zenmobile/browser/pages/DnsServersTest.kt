package dev.zenmobile.browser.pages

import dev.zenmobile.browser.settings.EngineSettings.DnsProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DnsServersTest {
    @Test
    fun `an own server counts only when it is the chosen one`() {
        val own = "https://dns.example/dns-query"
        assertEquals(DnsServers.CLOUDFLARE, DnsServers.address(DnsProvider.CLOUDFLARE, own))
        assertEquals(DnsServers.NEXT_DNS, DnsServers.address(DnsProvider.NEXT_DNS, own))
        assertEquals(own, DnsServers.address(DnsProvider.OWN, own))
    }

    @Test
    fun `without an own address the usual server is asked`() = assertEquals(DnsServers.CLOUDFLARE, DnsServers.address(DnsProvider.OWN, ""))

    @Test
    fun `an address is taken as providers write it`() {
        assertEquals("https://dns.example/dns-query", DnsServers.read(" https://dns.example/dns-query "))
        assertEquals("https://dns.example/dns-query", DnsServers.read("https://dns.example/dns-query{?dns}"))
        assertEquals("https://dns.example/abc123", DnsServers.read("dns.example/abc123"))
        assertEquals("https://192.0.2.1:8443/dns-query", DnsServers.read("https://192.0.2.1:8443/dns-query"))
        assertEquals("https://[2001:db8::1]/dns-query", DnsServers.read("https://[2001:db8::1]/dns-query"))
    }

    @Test
    fun `only secure addresses are taken`() {
        listOf("", "https://", "http://dns.example/dns-query", "tls://dns.example", "du žodžiai", "https://a@dns.example/", "https://dns.example/#x", "https:///dns-query")
            .forEach { assertNull(it, DnsServers.read(it)) }
    }

    @Test
    fun `what was read stays the same when read again`() =
        listOf(DnsServers.CLOUDFLARE, DnsServers.NEXT_DNS, "https://dns.example").forEach { assertEquals(it, DnsServers.read(it)) }
}
