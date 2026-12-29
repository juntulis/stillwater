package dev.zenmobile.browser.sync

import dev.zenmobile.sync.SyncError
import dev.zenmobile.sync.SyncHttpRequest
import dev.zenmobile.sync.SyncHttpResponse
import kotlinx.coroutines.runBlocking
import mozilla.appservices.viaduct.ClientSettings
import mozilla.appservices.viaduct.Method
import mozilla.appservices.viaduct.Request
import mozilla.appservices.viaduct.ViaductException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.UnknownHostException

class AccountNetworkTest {
    private val request = Request(Method.POST, "https://a.example/v1/token?x=%2F", mapOf("content-type" to "application/json"), "{}".toByteArray())
    private val settings = ClientSettings(60_000u, 10u, null, null)

    private fun status(code: Int) = SyncHttpResponse(code, mapOf("retry-after" to "5"), "atsakymas".toByteArray())

    @Test
    fun `requests and answers pass unchanged`() {
        var sent: SyncHttpRequest? = null
        val network =
            AccountNetwork {
                sent = it
                status(400)
            }
        val answer = runBlocking { network.sendRequest(request, settings) }
        assertEquals("POST", sent!!.method)
        assertEquals(request.url, sent.url.toString())
        assertEquals(request.headers, sent.headers)
        assertEquals("{}", String(sent.body!!))
        assertEquals(400, answer.status.toInt())
        assertEquals("5", answer.headers["retry-after"])
        assertEquals("atsakymas", String(answer.body))
        assertNull(network.trouble)
    }

    @Test
    fun `a refusal is told without what was asked`() {
        val network = AccountNetwork { SyncHttpResponse(401, emptyMap(), """{"code":401,"errno":110,"message":"paslaptis"}""".toByteArray()) }
        runBlocking { network.sendRequest(request, settings) }
        assertEquals("401 /v1/token errno 110", network.refusal)
        val unclear = AccountNetwork { status(400) }
        runBlocking { unclear.sendRequest(request, settings) }
        assertEquals("400 /v1/token errno null", unclear.refusal)
    }

    @Test
    fun `trouble with the servers is remembered`() {
        listOf(429, 500, 503).forEach { code ->
            val network = AccountNetwork { status(code) }
            assertEquals(code, runBlocking { network.sendRequest(request, settings) }.status.toInt())
            assertEquals(code, (network.trouble as SyncError.Http).status)
        }
        val network = AccountNetwork { throw UnknownHostException("a.example") }
        val error = assertThrows(ViaductException.NetworkException::class.java) { runBlocking { network.sendRequest(request, settings) } }
        assertFalse(error.message.contains("a.example"))
        assertTrue(network.trouble is IOException)
        assertFalse(network.trouble!!.message!!.contains("a.example"))
    }
}
