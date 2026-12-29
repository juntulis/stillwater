package dev.zenmobile.browser.pages

import dev.zenmobile.browser.pages.Connection.Safety
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.time.Instant

class ConnectionTest {
    @Test
    fun `an encrypted page is safe only when Gecko says so`() {
        assertEquals(Safety.SECURE, Connection.safety("https://example.org/", isSecure = true))
        assertEquals(Safety.WEAK, Connection.safety("https://example.org/", isSecure = false))
        assertEquals(Safety.WEAK, Connection.safety("HTTPS://example.org/", isSecure = false))
        assertEquals(Safety.NONE, Connection.safety("http://example.org/", isSecure = false))
    }

    @Test
    fun `what isn't from the web has no connection`() =
        listOf("about:blank", "data:text/html,x", "moz-extension://a/b.html", "").forEach {
            assertNull(it, Connection.safety(it, isSecure = true))
            assertNull(it, Connection.safety(it, isSecure = false))
        }

    @Test
    fun `reads what a certificate says`() {
        val certificate = Certificate(CertificateFactory.getInstance("X.509").generateCertificate(EXAMPLE.byteInputStream()) as X509Certificate)
        assertEquals(listOf("example.org", "*.example.org"), certificate.sites)
        assertEquals(Instant.parse("2026-11-24T23:09:04Z"), certificate.from)
        assertEquals(Instant.parse("2027-02-22T23:13:07Z"), certificate.until)
        // As openssl and sha256sum give it.
        assertEquals("7E:F9:5F:43:E2:13:A8:1F:6B:3F:47:2E:4A:3B:7E:D7:6E:0C:20:87:99:7C:C2:5A:A9:8A:25:CE:92:E5:B3:11", certificate.fingerprint)
    }
}

/** The public certificate of example.org. */
private const val EXAMPLE = """-----BEGIN CERTIFICATE-----
MIID6DCCA46gAwIBAgIQLGx6RlubK4dKpPdBTMaIyDAKBggqhkjOPQQDAjBRMQsw
CQYDVQQGEwJVUzEYMBYGA1UECgwPU1NMIENvcnBvcmF0aW9uMSgwJgYDVQQDDB9D
bG91ZGZsYXJlIFRMUyBJc3N1aW5nIEVDQyBDQSAzMB4XDTI2MTEyNDIzMDkwNFoX
DTI3MDIyMjIzMTMwN1owFjEUMBIGA1UEAwwLZXhhbXBsZS5vcmcwWTATBgcqhkjO
PQIBBggqhkjOPQMBBwNCAASu+wuxbv/ts4KGwycE8hEIY84dVpbkDAqyRVB9eicq
3+0gWZNvybj1HXZDddDm21cHpGQJVb+aRWAhNCTZJ5NWo4ICgTCCAn0wDAYDVR0T
AQH/BAIwADAfBgNVHSMEGDAWgBSDA/3n9vVKTRVB9O0iFtMyCj7KZjBsBggrBgEF
BQcBAQRgMF4wOQYIKwYBBQUHMAKGLWh0dHA6Ly9pLmNmLWkuc3NsLmNvbS9DbG91
ZGZsYXJlLVRMUy1JLUUzLmNlcjAhBggrBgEFBQcwAYYVaHR0cDovL28uY2YtaS5z
c2wuY29tMCUGA1UdEQQeMByCC2V4YW1wbGUub3Jngg0qLmV4YW1wbGUub3JnMCMG
A1UdIAQcMBowCAYGZ4EMAQIBMA4GDCsGAQQBgqkwAQMBATATBgNVHSUEDDAKBggr
BgEFBQcDATBTBgNVHR8ETDBKMEigRqBEhkJodHRwOi8vYy5jZi1pLnNzbC5jb20v
YWU4MDFlZDFjNTViYjU3OWQ3OTIwOGIwZDc3MmFjZmI4Y2MzYTIwOC5jcmwwDgYD
VR0PAQH/BAQDAgeAMA8GCSsGAQQBgtpLLAQCBQAwggEFBgorBgEEAdZ5AgQCBIH2
BIHzAPEAdwBGojlnxg22RofGbz35mZR2k6amESCEV9VV5+PQodm2RgAAAaIP2xa6
AAAEAwBIMEYCIQDmYG2la7Wu9gA2aumBZUHe0MOoV/PREOHBFtYnbQbp/AIhAJeZ
1axFGb001Jdmz5ayCzOO4tvv3Y4/xH9lpznogYeMAHYATGPcmOWcHauI9h6KPd6u
j6tEozd7X5uUw/uhnPzBviYAAAGiD9sW0gAABAMARzBFAiEAlQsx+QdWQ9Zo4aN0
6mUtN5z1smL+8s9qhWLwyLQdmEICICRf6ChYMG/W1UbtL6BlT+q7dJU4dXJ4m7qw
DYGO+1y/MAoGCCqGSM49BAMCA0gAMEUCIF4ogsxp/Sy9DyxU7FsXU5nAyfYDnGWm
jjrSlVZYXKWhAiEA1B5KU+rsQIoxccnxzJTnOhVgD3viiKJBN1lvEg+Yhv0=
-----END CERTIFICATE-----
"""
