package dev.zenmobile.sync

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

/** What reading tells the app. */
class ZenSnapshotTest {
    private val server = FakeSyncServer(pageSize = 2)

    private fun connection() = ZenConnection.open(server.credentials, server)

    private fun encrypted(cleartext: JSONObject) = RecordCrypto.encrypt(cleartext.toString().toByteArray(), server.collectionKey)

    @Test
    fun `records keep every field they arrived with, on the record and inside its data`() {
        val tab = ZenRecords.normal("t1", "https://a.example", "s1").put("futureTop", 1)
        tab.getJSONObject("data").put("futureData", JSONArray(listOf("x")))
        server.put(tab)

        val read = connection().readSnapshot().cleartexts.getValue("t1")

        assertEquals(Canonical.digest(tab), Canonical.digest(read))
        assertEquals(1, read.getInt("futureTop"))
    }

    @Test
    fun `what can't be decrypted or understood is unreadable, not missing`() {
        server.put(ZenRecords.space("s1", "Work"))
        server.putRaw("garbage", "{}")
        server.putRaw("otherKey", RecordCrypto.encrypt("{}".toByteArray(), server.syncKey))
        server.put(ZenWire.cleartext("newKind", "boost", JSONObject()))
        server.put(ZenWire.cleartext("noUrl", "tab", JSONObject().put("tabId", "noUrl")))
        server.put(JSONObject().put("id", "badContainer").put("kind", "container").put("data", JSONObject.NULL))

        val snapshot = connection().readSnapshot()

        assertEquals(setOf("garbage", "otherKey", "newKind", "noUrl", "badContainer"), snapshot.unreadable)
        assertEquals(setOf("s1"), snapshot.cleartexts.keys)
    }

    @Test
    fun `a record stored under another record's id is unreadable, and so is its tombstone`() {
        server.putRaw("t1", encrypted(ZenRecords.normal("t2", "https://a.example", "s1")))
        server.putRaw("t3", encrypted(ZenWire.tombstone("t4")))

        val snapshot = connection().readSnapshot()

        assertEquals(setOf("t1", "t3"), snapshot.unreadable)
        assertTrue(snapshot.tombstones.isEmpty())
    }

    @Test
    fun `containers are kept as they are and tombstones are told apart`() {
        server.put(ZenWire.cleartext("c1", "container", JSONObject().put("name", "Work")))
        server.delete("t1")

        val snapshot = connection().readSnapshot()

        assertEquals(setOf("c1"), snapshot.cleartexts.keys)
        assertEquals(setOf("t1"), snapshot.tombstones)
        assertTrue(snapshot.unreadable.isEmpty())
    }

    @Test
    fun `a write is conditional on what was read, and on absence for a new record`() {
        server.put(ZenRecords.space("s1", "Work"))
        val connection = connection()
        val snapshot = connection.readSnapshot()
        server.put(ZenRecords.space("s1", "Renamed on desktop"))
        server.put(ZenRecords.space("s2", "Made on desktop"))

        listOf("s1", "s2").forEach { id ->
            val result = connection.storage.write(SPACES_COLLECTION, id, encrypted(ZenRecords.space(id, "Phone")), snapshot.conditionFor(id))
            assertTrue(id, result is PutResult.Conflict)
        }
        assertEquals("Renamed on desktop", server.cleartext("s1")!!.getJSONObject("data").getString("name"))
        assertEquals("Made on desktop", server.cleartext("s2")!!.getJSONObject("data").getString("name"))
    }

    @Test
    fun `a write goes through when nothing changed since the read`() {
        server.put(ZenRecords.space("s1", "Work"))
        val connection = connection()
        val snapshot = connection.readSnapshot()

        listOf("s1", "s2").forEach { id ->
            val result = connection.storage.write(SPACES_COLLECTION, id, encrypted(ZenRecords.space(id, "Phone")), snapshot.conditionFor(id))
            assertTrue(id, result is PutResult.Ok)
            assertEquals("Phone", server.cleartext(id)!!.getJSONObject("data").getString("name"))
        }
    }

    @Test
    fun `the format version is known only when it is a whole number`() {
        listOf(null to null, 2 to 2, 4 to 4, 3.5 to null, "3" to null, JSONObject.NULL to null, 3 to 3).forEach { (version, expected) ->
            server.engineVersion = version
            assertEquals("$version", expected, connection().engineVersion())
        }
    }

    @Test
    fun `ordinary tabs are synced when desktop says so`() {
        listOf(null, false, true).forEach { pref ->
            server.normalTabsPref = pref
            assertEquals(pref, connection().normalTabsEnabled())
        }
        server.damagedPrefs = true
        assertNull(connection().normalTabsEnabled())
    }

    @Test
    fun `only what is new is read when the rest is known`() {
        listOf("s1", "s2", "s3").forEach { server.put(ZenRecords.space(it, it)) }
        server.putRaw("x", "{}")
        val connection = connection()
        val known = connection.readSnapshot()
        assertEquals(Canonical.digest(known.cleartexts.getValue("s1")), Canonical.digest(connection.readSnapshot(known).cleartexts.getValue("s1")))

        server.put(ZenRecords.space("s2", "Renamed"))
        server.delete("s3")
        server.put(ZenRecords.space("x", "Repaired"))
        server.putRaw("s1", "{}")
        server.put(ZenRecords.space("s4", "New"))
        val delta = connection.readSnapshot(known)
        val whole = connection.readSnapshot()

        assertEquals(whole.records.associate { it.id to (it as ZenSpace).name }, delta.records.associate { it.id to (it as ZenSpace).name })
        assertEquals(setOf("s2", "x", "s4"), delta.cleartexts.keys)
        assertEquals(whole.cleartexts.keys, delta.cleartexts.keys)
        assertEquals(setOf("s3") to setOf("s1"), delta.tombstones to delta.unreadable)
        assertEquals(whole.modified, delta.modified)
        assertEquals(whole.lastModified, delta.lastModified)
        val urls = server.requests.map { it.url.query.orEmpty() }
        assertTrue("$urls", urls.any { "newer=" in it && "offset=" in it })
    }

    @Test
    fun `another application's prefs say nothing about desktop`() {
        server.normalTabsPref = true
        server.prefsId = "dGh1bmRlcmJpcmQ="

        assertNull(connection().normalTabsEnabled())
    }

    @Test
    fun `keys of the wrong length are refused when they are read`() {
        val encoder = Base64.getEncoder()
        val short = encoder.encodeToString(ByteArray(16))
        val full = encoder.encodeToString(ByteArray(32))

        listOf(short to full, full to short, "" to full).forEach { (encryption, hmac) ->
            assertThrows(SyncError.Crypto::class.java) { KeyBundle.fromBase64Pair(encryption, hmac) }
        }
    }

    @Test
    fun `credentials don't show up in text`() {
        assertFalse(server.credentials.toString().contains("access-token"))
    }
}
