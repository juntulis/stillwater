package dev.zenmobile.browser.pages

import android.net.http.SslCertificate
import org.mozilla.geckoview.GeckoSession.ProgressDelegate.SecurityInformation
import org.mozilla.geckoview.WebRequestError
import java.security.MessageDigest
import java.security.cert.CertificateParsingException
import java.security.cert.X509Certificate
import java.time.Instant

/** How the page that is here came from its site, or why it didn't. */
internal class Connection(
    val safety: Safety,
    /** What the site proved with who it is. */
    val certificate: Certificate? = null,
) {
    enum class Safety {
        /** Encrypted, and the site is who it says. */
        SECURE,

        /** Encrypted, but not all of it, or by someone the user has let through. */
        WEAK,

        /** Anyone on the way can read it and change it. */
        NONE,

        /** It couldn't be made safe, so there is no page. */
        REFUSED,
    }

    companion object {
        /** Null for what isn't from the web. */
        fun of(
            address: String,
            info: SecurityInformation,
        ): Connection? = safety(address, info.isSecure && !info.isException)?.let { Connection(it, info.certificate?.let(::Certificate)) }

        fun safety(
            address: String,
            isSecure: Boolean,
        ): Safety? =
            when {
                !Links.isWeb(address) -> null
                isSecure -> Safety.SECURE
                Links.scheme(address) == "https" -> Safety.WEAK
                else -> Safety.NONE
            }

        /** Null when it isn't the safety that was missing. Gecko doesn't hand over the certificate it has refused. */
        fun of(error: WebRequestError): Connection? = if (ErrorPage.reason(error.code, error.category) == ErrorPage.Reason.INSECURE) Connection(Safety.REFUSED) else null
    }
}

/** What a certificate says. Whether that is true is for Gecko to tell. */
internal class Certificate(private val x509: X509Certificate) {
    class Name(
        val name: String?,
        val organization: String?,
    )

    val owner: Name get() = nameOf(names.issuedTo)
    val issuer: Name get() = nameOf(names.issuedBy)
    val from: Instant get() = x509.notBefore.toInstant()
    val until: Instant get() = x509.notAfter.toInstant()

    /** The sites it is for. */
    val sites: List<String> by lazy {
        try {
            x509.subjectAlternativeNames.orEmpty().filter { it[0] == DNS || it[0] == IP }.map { it[1].toString() }
        } catch (_: CertificateParsingException) {
            emptyList()
        }
    }

    /** Nobody can make another certificate with the same one. */
    val fingerprint: String by lazy { MessageDigest.getInstance("SHA-256").digest(x509.encoded).joinToString(":") { "%02X".format(it) } }

    private val names by lazy { SslCertificate(x509) }

    private fun nameOf(name: SslCertificate.DName?) = Name(name?.cName?.ifBlank { null }, name?.oName?.ifBlank { null })

    private companion object {
        /** What kind of name it is, as the certificates' own standard numbers them. */
        const val DNS = 2
        const val IP = 7
    }
}
