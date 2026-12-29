package dev.zenmobile.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class ZenWatchTest {
    private val server = FakeSyncServer().apply { put(ZenRecords.space("s1", "Work")) }
    private var offline = false
    private val watch =
        ZenWatch {
            ZenConnection.open(server.credentials) { request -> if (offline) throw IOException() else server.execute(request) }
        }

    private fun look(always: Boolean = false) = watch.look(always)?.snapshot?.cleartexts?.keys

    /** The paths asked for while [action] ran. */
    private fun asked(action: () -> Unit): List<String> {
        val before = server.requests.size
        action()
        return server.requests.drop(before).map { it.url.path.removePrefix("/1.5/1") }
    }

    @Test
    fun `everything is read the first time, then only when something changed`() {
        assertEquals(setOf("s1"), look())
        assertEquals(listOf("/info/collections"), asked { assertNull(look()) })

        server.put(ZenRecords.space("s2", "Home"))
        assertEquals(listOf("/info/collections", "/storage/spaces"), asked { assertEquals(setOf("s1", "s2"), look()) })
        assertNull(look())
    }

    @Test
    fun `it is read again when asked to, and when the computer's settings changed`() {
        look()
        assertEquals(setOf("s1"), look(always = true))

        server.normalTabsPref = true
        assertEquals(setOf("s1"), look())
        server.prefsModified++
        assertEquals(setOf("s1"), look())
        server.engineVersion = 3
        assertEquals(setOf("s1"), look())
        server.clientsModified++
        assertEquals(setOf("s1"), look())
        assertNull(look())
    }

    @Test
    fun `only what changed is asked for`() {
        server.engineVersion = 3
        server.normalTabsPref = true
        look()
        val prefs = "/storage/prefs/${BsoIds.encode(server.prefsId)}"
        assertEquals(listOf("/info/collections", prefs, "/storage/crypto/keys"), asked { server.prefsModified++.also { look() } })
        assertEquals(listOf("/info/collections", "/info/collection_counts"), asked { server.clientsModified++.also { look() } })
        server.put(ZenRecords.space("s2", "Home"))
        look()
        assertTrue("newer=" in server.requests.last().url.query)
    }

    @Test
    fun `an emptied server is read whole`() {
        server.engineVersion = 3
        server.put(ZenRecords.space("s2", "Home"))
        look()
        server.wipe()
        server.put(ZenRecords.space("s1", "Work"))
        assertEquals(setOf("s1"), look())
    }

    @Test
    fun `old credentials are replaced without reading everything again`() {
        look()
        server.expire()

        val asked = asked { assertNull(look()) }
        assertTrue("$asked", "/1.0/sync/1.5" in asked && "/storage/spaces" !in asked)
    }

    @Test
    fun `new keys are fetched when they changed`() {
        look()
        server.keysModified++

        assertTrue("/storage/crypto/keys" in asked { assertEquals(setOf("s1"), look()) })
        assertNull(look())
    }

    @Test
    fun `keys that change right after they were read are fetched the next time`() {
        server.afterKeys = {
            server.afterKeys = {}
            server.keysModified++
        }
        look()
        assertTrue("/storage/crypto/keys" in asked { assertEquals(setOf("s1"), look()) })
        assertNull(look())
    }

    @Test
    fun `what changed during a failure isn't missed`() {
        look()
        server.put(ZenRecords.space("s2", "Home"))
        server.afterPage = { error("stopped halfway") }
        assertThrows(IllegalStateException::class.java) { look() }
        server.afterPage = {}
        assertEquals(setOf("s1", "s2"), look())

        offline = true
        assertThrows(IOException::class.java) { look() }
        offline = false
        assertNull(look())
    }

    @Test
    fun `a change while reading is noticed the next time`() {
        server.afterPage = {
            server.afterPage = {}
            server.put(ZenRecords.space("s2", "Home"))
        }
        assertEquals(setOf("s1"), look())
        assertEquals(setOf("s1", "s2"), look())
    }

    @Test
    fun `another account starts from nothing`() {
        look()
        watch.forget()
        assertEquals(setOf("s1"), look())
    }

    @Test
    fun `devices are counted, if the server counts`() {
        val connection = ZenConnection.open(server.credentials, server)
        assertEquals(1, connection.devices())
        server.devices = null
        assertNull(connection.devices())
        assertTrue(server.writes.isEmpty())
    }

    @Test
    fun `the servers' wish to be left alone is remembered`() {
        var now = 1_000L
        val polite = PoliteTransport(server) { now }
        ZenConnection.open(server.credentials, polite)
        assertEquals(0, polite.quietUntil)

        server.extraHeaders = mapOf("x-weave-backoff" to "60", "retry-after" to "soon")
        val connection = ZenConnection.open(server.credentials, polite)
        assertEquals(61_000, polite.quietUntil)

        // A shorter one later doesn't cancel it.
        now = 2_000
        server.extraHeaders = mapOf("retry-after" to "5")
        connection.changes()
        assertEquals(61_000, polite.quietUntil)
        server.extraHeaders = mapOf("x-backoff" to "99999999999")
        connection.changes()
        assertEquals(2_000 + 86_400_000L, polite.quietUntil)
    }
}
