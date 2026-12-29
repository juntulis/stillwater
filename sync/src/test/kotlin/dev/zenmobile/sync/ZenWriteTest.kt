package dev.zenmobile.sync

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** What may reach the server, whatever the app asks to write. */
class ZenWriteTest {
    private val server =
        FakeSyncServer().apply {
            engineVersion = 3
            normalTabsPref = true
            put(ZenRecords.space("s1", "Work"))
            put(ZenRecords.pinned("p1", "https://p1.example", "s1"))
            put(ZenRecords.normal("n1", "https://n1.example", "s1"))
        }
    private val watch = ZenWatch { ZenConnection.open(server.credentials, server) }

    private fun write(
        vararg records: JSONObject,
        openTabs: Boolean = false,
    ) = watch.write(records.associateBy { it.getString("id") }, openTabs)

    /** Looks, then writes; what was written. */
    private fun written(
        vararg records: JSONObject,
        openTabs: Boolean = false,
    ): Set<String> {
        watch.look(always = true)
        return write(*records, openTabs = openTabs).records.keys
    }

    @Test
    fun `a tab closed here is deleted there`() {
        assertEquals(setOf("p1", "n1"), written(ZenWire.tombstone("p1"), ZenWire.tombstone("n1")))
        assertTrue(ZenWire.isTombstone(server.cleartext("n1")!!))
        assertEquals(setOf("p1", "n1"), watch.look()!!.snapshot.tombstones)
        assertNull(watch.look())
    }

    @Test
    fun `the view knows what was written, and the next look reads what others wrote meanwhile`() {
        watch.look()
        server.put(ZenRecords.normal("n2", "https://n2.example", "s1"))
        val done = write(ZenRecords.normal("new", "https://new.example", "s1"), ZenWire.tombstone("n1"))

        assertEquals(setOf("s1", "p1", "new"), done.view.snapshot.cleartexts.keys)
        assertEquals(setOf("n1"), done.view.snapshot.tombstones)
        assertFalse(done.conflict)
        assertEquals(setOf("s1", "p1", "new", "n2"), watch.look()!!.snapshot.cleartexts.keys)
        // Written again without looking: the server's new times are known.
        assertEquals(setOf("new"), write(ZenWire.tombstone("new")).records.keys)
    }

    @Test
    fun `what changed there meanwhile isn't overwritten`() {
        watch.look()
        server.put(ZenRecords.pinned("p1", "https://changed.example", "s1"))
        val done = write(ZenWire.tombstone("n1"), ZenWire.tombstone("p1"), ZenRecords.normal("new", "https://new.example", "s1"))

        assertTrue(done.conflict)
        assertEquals(setOf("n1"), done.records.keys)
        assertEquals("https://changed.example", server.cleartext("p1")!!.getJSONObject("data").getString("url"))
        assertNull(server.cleartext("new"))
    }

    @Test
    fun `writing stops when the user says so`() {
        watch.look()
        var left = 1
        val records = listOf("p1", "n1").associateWith(ZenWire::tombstone)
        assertEquals(setOf("p1"), watch.write(records, false) { left-- > 0 }.records.keys)
        assertFalse(ZenWire.isTombstone(server.cleartext("n1")!!))
    }

    @Test
    fun `what belongs together is written whole or not at all`() {
        listOf("n2", "n3").forEach { server.put(ZenRecords.normal(it, "https://$it.example", "s1")) }
        server.put(split("g", "n1", "n2"))
        watch.look()
        val records = listOf(ZenWire.tombstone("g"), split("h", "n1", "n2"), ZenWire.tombstone("n3")).associateBy { it.getString("id") }
        assertEquals(emptySet<String>(), watch.write(records, false, together = 2) { false }.records.keys)
        var left = 1
        assertEquals(setOf("g", "h"), watch.write(records, false, together = 2) { left-- > 0 }.records.keys)
        assertFalse(ZenWire.isTombstone(server.cleartext("n3")!!))
    }

    @Test
    fun `another format is never written`() {
        listOf(null, 2, 4).forEach { version ->
            server.engineVersion = version
            assertEquals(emptySet<String>(), written(ZenWire.tombstone("p1")))
        }
        assertTrue(server.writes.isEmpty())
    }

    @Test
    fun `ordinary tabs are written only when desktop syncs them`() {
        val ordinary =
            arrayOf(
                ZenWire.tombstone("n1"),
                ZenRecords.normal("new", "https://new.example", "s1"),
                // Neither pinned here nor unpinned here.
                ZenRecords.normal("p1", "https://p1.example", "s1"),
            )
        server.normalTabsPref = false
        assertEquals(emptySet<String>(), written(*ordinary, ZenRecords.pinned("n1", "https://n1.example", "s1"), openTabs = true))
        // Desktop doesn't say: then the user has to.
        server.normalTabsPref = null
        assertEquals(emptySet<String>(), written(*ordinary))
        assertEquals(setOf("p2"), written(ZenRecords.pinned("p2", "https://p2.example", "s1")))
        assertEquals(setOf("n1", "new"), written(ordinary[0], ordinary[1], openTabs = true))
    }

    @Test
    fun `a tab that isn't surely pinned counts as an ordinary one`() {
        fun unclear(id: String) = ZenRecords.pinned(id, "https://$id.example", "s1").apply { getJSONObject("data").remove("pinned") }
        server.normalTabsPref = false
        server.put(unclear("u1"))
        assertEquals(emptySet<String>(), written(ZenWire.tombstone("u1"), unclear("u2")))
        server.normalTabsPref = true
        assertEquals(setOf("u1", "u2"), written(ZenWire.tombstone("u1"), unclear("u2")))
    }

    @Test
    fun `nothing is deleted while something can't be read, and that is left alone`() {
        server.putRaw("x", "{}")
        assertEquals(setOf("new"), written(ZenWire.tombstone("p1"), ZenRecords.pinned("x", "https://x.example", "s1"), ZenRecords.normal("new", "https://new.example", "s1")))
    }

    @Test
    fun `what was deleted there doesn't come back`() {
        server.delete("p1")
        assertEquals(emptySet<String>(), written(ZenRecords.pinned("p1", "https://p1.example", "s1"), ZenWire.tombstone("p1"), ZenWire.tombstone("unknown")))
    }

    @Test
    fun `unknown fields can't get lost`() {
        val tab = ZenRecords.pinned("p1", "https://p1.example", "s1")
        tab.getJSONObject("data").put("future", 1)
        server.put(tab)
        assertEquals(emptySet<String>(), written(ZenRecords.pinned("p1", "https://other.example", "s1")))
        tab.getJSONObject("data").put("url", "https://other.example")
        assertEquals(setOf("p1"), written(tab))
        tab.put("top", 1)
        server.put(tab)
        assertEquals(emptySet<String>(), written(JSONObject(tab.toString()).apply { remove("top") }))
    }

    private fun split(
        id: String,
        vararg tabs: String,
        pinned: Boolean? = false,
    ) = ZenWire.cleartext(id, "split", JSONObject().put("splitId", id).put("gridType", "grid").put("pinned", pinned).put("tabs", JSONArray(tabs.toList())))

    @Test
    fun `a split is written when all its tabs are there or go before it`() {
        val new = ZenRecords.normal("new", "https://new.example", "s1")
        assertEquals(emptySet<String>(), written(split("g", "n1", "new")))
        assertEquals(listOf("new"), written(split("g", "n1", "new"), new).toList())
        server.delete("new")
        val newer = ZenRecords.normal("newer", "https://new.example", "s1")
        assertEquals(listOf("newer", "g"), written(newer, split("g", "n1", "newer")).toList())
        // Nor with one that has just been closed.
        assertEquals(setOf("newer"), written(ZenWire.tombstone("newer"), split("h", "n1", "newer")))
    }

    @Test
    fun `what desktop couldn't show as a split isn't written`() {
        (2..5).forEach { server.put(ZenRecords.normal("n$it", "https://n$it.example", "s1")) }
        val wrong =
            listOf(
                split("a", "n1"),
                split("b", "n1", "n1"),
                split("c", "n1", "n2", "n3", "n4", "n5"),
                split("d", "n1", "s1"),
                split("e", "n1", "p1"),
                split("f", "n1", "n2", pinned = true),
                split("g", "n1", "n2").apply { getJSONObject("data").put("splitId", "other") },
                // An id isn't used for something else.
                split("n1", "n2", "n3"),
            )
        assertEquals(emptySet<String>(), written(*wrong.toTypedArray()))
        val both = split("n1", "n2", "n3")
        server.cleartext("n1")!!.getJSONObject("data").let { tab -> tab.keys().forEach { if (!both.getJSONObject("data").has(it)) both.getJSONObject("data").put(it, tab.get(it)) } }
        assertEquals(emptySet<String>(), written(both))
        assertEquals(setOf("i"), written(split("i", "n1", "n2", "n3", "n4")))
        assertEquals(emptySet<String>(), written(ZenRecords.normal("i", "https://i.example", "s1")))
    }

    @Test
    fun `a split of ordinary tabs is one of them`() {
        (2..4).forEach { server.put(ZenRecords.pinned("p$it", "https://p$it.example", "s1")) }
        (2..4).forEach { server.put(ZenRecords.normal("n$it", "https://n$it.example", "s1")) }
        server.put(split("open", "n1", "n2"))
        server.put(split("unclear", "p3", "p4", pinned = null))
        server.normalTabsPref = false
        assertEquals(setOf("pins"), written(ZenWire.tombstone("open"), ZenWire.tombstone("unclear"), split("new", "n3", "n4"), split("pins", "p1", "p2", pinned = true)))
        server.normalTabsPref = true
        assertEquals(setOf("open", "pins"), written(ZenWire.tombstone("open"), ZenWire.tombstone("pins")))
    }

    @Test
    fun `a split changed or deleted here can't lose anything`() {
        server.put(ZenRecords.normal("n2", "https://n2.example", "s1"))
        server.put(ZenRecords.normal("n3", "https://n3.example", "s1"))
        server.put(split("g", "n1", "n2").apply { getJSONObject("data").put("future", 1) })
        assertEquals(emptySet<String>(), written(split("g", "n1", "n3")))
        assertEquals(setOf("g"), written(split("g", "n1", "n3").apply { getJSONObject("data").put("future", 1) }))
        server.putRaw("x", "{}")
        assertEquals(emptySet<String>(), written(ZenWire.tombstone("g")))
        server.delete("x")
        assertEquals(setOf("g"), written(ZenWire.tombstone("g")))
        assertEquals(emptySet<String>(), written(split("g", "n1", "n2")))
    }

    @Test
    fun `a split keeps the tabs that desktop doesn't tell about`() {
        listOf("n2", "n3").forEach { server.put(ZenRecords.normal(it, "https://$it.example", "s1")) }
        server.put(split("g", "n1", "untold", "n2"))
        assertEquals(setOf("g"), written(split("g", "untold", "n2")))
        assertEquals(setOf("g"), written(split("g", "untold", "n2", "n3")))
        assertEquals(emptySet<String>(), written(split("g", "untold", "n2", "another")))
        server.delete("untold")
        assertEquals(emptySet<String>(), written(split("g", "untold", "n2")))
    }

    @Test
    fun `a tab isn't put into a second split`() {
        listOf("n2", "n3").forEach { server.put(ZenRecords.normal(it, "https://$it.example", "s1")) }
        server.put(split("g", "n1", "n2", "n3"))
        val new = split("h", "n1", "n3")
        assertEquals(emptySet<String>(), written(new))
        assertEquals(listOf("g"), written(split("g", "n1", "n2"), new).toList())
        assertEquals(listOf("g", "h"), written(ZenWire.tombstone("g"), new).toList())
        assertEquals(emptySet<String>(), written(split("i", "n1", "n2")))
    }

    @Test
    fun `what the view allows is what gets written`() {
        val view = watch.look(always = true)!!
        val new = ZenRecords.normal("new", "https://new.example", "s1")
        val records = listOf(split("early", "n1", "new"), new, split("g", "n1", "new"), split("h", "n1", "missing")).associateBy { it.getString("id") }
        assertEquals(listOf("new", "g"), view.allowed(records).keys.toList())
        assertEquals(listOf("new", "g"), watch.write(records, false).records.keys.toList())
    }

    @Test
    fun `only tabs and splits are written, each under its own id`() {
        val stranger = ZenRecords.pinned("p1", "https://p1.example", "s1").apply { getJSONObject("data").put("tabId", "p2") }
        assertEquals(emptySet<String>(), written(ZenWire.tombstone("s1"), ZenRecords.space("s2", "Home"), stranger))
        watch.look(always = true)
        // There is one there that isn't what its id says: it isn't to be deleted either.
        server.put(ZenRecords.pinned("p1", "https://p1.example", "s1").apply { getJSONObject("data").put("tabId", "p2") })
        assertEquals(emptySet<String>(), written(ZenWire.tombstone("p1")))
        assertTrue(watch.write(mapOf("p9" to ZenRecords.pinned("p1", "https://p1.example", "s1")), false).records.isEmpty())
        assertTrue(server.writes.isEmpty())
    }

    @Test
    fun `nothing is written without a look right before`() {
        assertThrows(IllegalStateException::class.java) { write(ZenWire.tombstone("p1")) }
        watch.look()
        server.expire()
        // The credentials are too old: that is an error, and then everything starts with a look.
        assertThrows(SyncError.Http::class.java) { write(ZenWire.tombstone("p1")) }
        assertThrows(IllegalStateException::class.java) { write(ZenWire.tombstone("p1")) }
        assertEquals(setOf("p1"), written(ZenWire.tombstone("p1")))
    }

    @Test
    fun `the phone is listed among the devices, and its record renewed now and then`() {
        val device = SyncDevice(SyncDevice.newId(), "Phone", "account-id", "1.0", "app.package")
        assertTrue(device.id, device.id.matches(Regex("[A-Za-z0-9_-]{12}")))
        val connection = ZenConnection.open(server.credentials, server)
        val now = 2_000L
        connection.introduce(device, now)
        val record = server.clients.getValue(device.id)
        assertEquals(listOf(device.id, "Phone", "mobile", "account-id"), listOf("id", "name", "type", "fxaDeviceId").map(record::getString))
        assertEquals("1.5", record.getJSONArray("protocols").getString(0))
        assertEquals(21 * 86_400, server.clientsTtl[device.id])

        // Firefox leaves messages there.
        record.put("commands", "kept")
        connection.introduce(device, now)
        assertEquals(1, server.writes.size)
        connection.introduce(device.copy(accountId = "another"), now)
        assertEquals(2, server.writes.size)
        connection.introduce(device.copy(accountId = "another"), now + 8 * 86_400_000L)
        assertEquals(3, server.writes.size)
        assertEquals("kept", server.clients.getValue(device.id).getString("commands"))
    }
}
