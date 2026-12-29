package dev.zenmobile.browser.pages

import dev.zenmobile.browser.settings.EngineSettings.DnsProvider
import java.net.URI
import java.net.URISyntaxException

/** The servers that can be asked for addresses of sites over HTTPS. */
internal object DnsServers {
    // The two that Firefox offers, at the addresses made for it.
    const val CLOUDFLARE = "https://mozilla.cloudflare-dns.com/dns-query"
    const val NEXT_DNS = "https://firefox.dns.nextdns.io/"

    /** While there is no [own] address yet, Firefox's default server is asked. */
    fun address(
        provider: DnsProvider,
        own: String,
    ): String =
        when (provider) {
            DnsProvider.CLOUDFLARE -> CLOUDFLARE
            DnsProvider.NEXT_DNS -> NEXT_DNS
            DnsProvider.OWN -> own.ifEmpty { CLOUDFLARE }
        }

    /** The address of a server the way Gecko wants it, or null when what was [typed] can't be one. */
    fun read(typed: String): String? {
        // Providers often give it as a template.
        val text = typed.trim().removeSuffix("{?dns}")
        val address = if ("://" in text) text else "https://$text"
        val uri =
            try {
                URI(address)
            } catch (_: URISyntaxException) {
                return null
            }
        val fits = uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrEmpty() && uri.rawUserInfo == null && uri.rawFragment == null
        return address.takeIf { fits }
    }
}
