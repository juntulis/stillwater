package dev.zenmobile.browser

import java.net.IDN

/** The endings a domain can have, as told by IANA (data.iana.org/TLD/tlds-alpha-by-domain.txt), and those kept for home networks and tests. */
internal object DomainEndings {
    private val own = setOf("local", "localhost", "internal", "test", "example", "invalid")

    private val known: Set<String> by lazy {
        val file = DomainEndings::class.java.getResourceAsStream("domain-endings.txt") ?: return@lazy emptySet()
        file.bufferedReader().useLines { lines -> lines.filterNot { it.startsWith("#") }.mapTo(HashSet(own)) { it.trim().lowercase() } }
    }

    fun exists(ending: String): Boolean {
        // They are listed the way Gecko asks for them: `xn--…`.
        val ascii = runCatching { IDN.toASCII(ending) }.getOrDefault(ending).lowercase()
        return known.isEmpty() || ascii in known
    }
}
