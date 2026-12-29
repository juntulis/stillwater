package dev.zenmobile.sync

import com.sun.net.httpserver.HttpServer
import org.junit.Assert.assertEquals
import org.junit.Test
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URI

class UrlConnectionTransportTest {
    @Test
    fun `the servers are told the app's name, and not the phone's`() {
        val told = mutableListOf<String?>()
        val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        server.createContext("/") {
            told += it.requestHeaders.getFirst("User-Agent")
            it.sendResponseHeaders(204, -1)
            it.close()
        }
        server.start()
        try {
            val url = URI("http://${server.address.address.hostAddress}:${server.address.port}/").toURL()
            assertEquals(204, UrlConnectionTransport().execute(SyncHttpRequest("GET", url, emptyMap(), null)).status)
        } finally {
            server.stop(0)
        }
        assertEquals(listOf<String?>(USER_AGENT), told)
    }
}
