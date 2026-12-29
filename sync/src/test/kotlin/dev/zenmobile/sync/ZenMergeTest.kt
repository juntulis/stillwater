package dev.zenmobile.sync

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The conflict rules of docs/PLANAS.md, one record at a time. */
class ZenMergeTest {
    private fun tab(url: String) = ZenRecords.normal("t", url, "s")

    private val old = tab("https://old.example")
    private val phone = tab("https://phone.example")
    private val desktop = tab("https://desktop.example")

    private fun base(vararg records: JSONObject) =
        SyncBase(records.associate { it.getString("id") to BaseEntry(Canonical.digest(it), 1.0) })

    private fun phoneHas(vararg records: JSONObject) = records.associateBy { it.getString("id") }

    private fun server(
        vararg records: JSONObject,
        tombstones: Set<String> = emptySet(),
        unreadable: Set<String> = emptySet(),
        modified: Double = 1.0,
    ) = ZenSnapshot(
        records.mapNotNull(ZenWire::decode),
        records.associateBy { it.getString("id") },
        tombstones,
        unreadable,
        (records.map { it.getString("id") } + tombstones + unreadable).associateWith { modified },
        modified,
    )

    private fun plan(
        base: SyncBase,
        local: Map<String, JSONObject>,
        server: ZenSnapshot,
        closed: Set<String> = emptySet(),
    ) = ZenMerge.plan(base, local, closed, server)

    private fun MergePlan.assertQuiet() {
        assertTrue("uploads $uploads", uploads.isEmpty())
        assertTrue("tombstones $tombstones", tombstones.isEmpty())
    }

    @Test
    fun `nothing changed, nothing written`() {
        val plan = plan(base(old), phoneHas(old), server(old))

        plan.assertQuiet()
        assertEquals(old, plan.localAfter["t"])
        assertEquals(Canonical.digest(old), plan.baseAfter["t"])
    }

    @Test
    fun `a change on one side wins`() {
        assertEquals(phone, plan(base(old), phoneHas(phone), server(old)).uploads["t"])

        val theirs = plan(base(old), phoneHas(old), server(desktop))
        theirs.assertQuiet()
        assertEquals(desktop, theirs.localAfter["t"])
    }

    @Test
    fun `changed on both sides, the server wins whatever its clock says`() {
        listOf(0.0, 1.0, 9999999999.0).forEach { modified ->
            val plan = plan(base(old), phoneHas(phone), server(desktop, modified = modified))

            plan.assertQuiet()
            assertEquals(desktop, plan.localAfter["t"])
        }
    }

    @Test
    fun `closed on one side and untouched on the other, it closes on both`() {
        val here = plan(base(old), phoneHas(), server(old), closed = setOf("t"))
        assertEquals(setOf("t"), here.tombstones)
        assertTrue(here.localAfter.isEmpty() && here.baseAfter.isEmpty())

        val there = plan(base(old), phoneHas(old), server(tombstones = setOf("t")))
        there.assertQuiet()
        assertTrue(there.localAfter.isEmpty() && there.baseAfter.isEmpty())
    }

    @Test
    fun `closed on one side and changed on the other, the changed tab stays`() {
        val changedThere = plan(base(old), phoneHas(), server(desktop), closed = setOf("t"))
        changedThere.assertQuiet()
        assertEquals(desktop, changedThere.localAfter["t"])

        val changedHere = plan(base(old), phoneHas(phone), server(tombstones = setOf("t")))
        assertEquals(phone, changedHere.uploads["t"])
        assertEquals(phone, changedHere.localAfter["t"])
    }

    @Test
    fun `missing here without being closed is not a delete, it comes back`() {
        val space = ZenRecords.space("s", "Work")
        val layout = ZenRecords.layout(listOf("s"))
        val container = ZenWire.cleartext("c", "container", JSONObject().put("name", "Work"))

        val plan = plan(base(old, space, layout, container), phoneHas(), server(old, space, layout, container))

        plan.assertQuiet()
        assertEquals(setOf("t", "s", LAYOUT_RECORD_ID, "c"), plan.localAfter.keys)
    }

    @Test
    fun `an emptied server deletes nothing here`() {
        val plan = plan(base(old), phoneHas(old), server())

        assertEquals(old, plan.localAfter["t"])
        assertEquals(old, plan.uploads["t"])
    }

    @Test
    fun `without a base nothing is ever deleted`() {
        val other = ZenRecords.normal("u", "https://u.example", "s")
        val apart = plan(SyncBase(), phoneHas(phone), server(other))
        assertTrue(apart.tombstones.isEmpty())
        assertEquals(setOf("t", "u"), apart.localAfter.keys)

        val sameId = plan(SyncBase(), phoneHas(phone), server(desktop))
        sameId.assertQuiet()
        assertEquals(desktop, sameId.localAfter["t"])

        val closedThere = plan(SyncBase(), phoneHas(phone), server(tombstones = setOf("t")))
        assertEquals(phone, closedThere.localAfter["t"])

        val closedHere = plan(SyncBase(), phoneHas(), server(old), closed = setOf("t"))
        closedHere.assertQuiet()
        assertEquals(old, closedHere.localAfter["t"])
    }

    @Test
    fun `anything unreadable holds back every delete, and the delete happens once it's readable`() {
        val held = plan(base(old), phoneHas(), server(old, unreadable = setOf("x")), closed = setOf("t"))
        held.assertQuiet()
        assertEquals(setOf("t"), held.deferredDeletes)
        assertNull(held.localAfter["t"])

        val next = SyncBase(held.baseAfter.mapValues { BaseEntry(it.value, 1.0) })
        assertEquals(setOf("t"), plan(next, held.localAfter, server(old), closed = held.deferredDeletes).tombstones)

        val changedMeanwhile = plan(next, held.localAfter, server(desktop), closed = held.deferredDeletes)
        changedMeanwhile.assertQuiet()
        assertEquals(desktop, changedMeanwhile.localAfter["t"])
    }

    @Test
    fun `closed and opened again is not closed`() {
        val plan = plan(base(old), phoneHas(old), server(old), closed = setOf("t"))

        plan.assertQuiet()
        assertEquals(old, plan.localAfter["t"])
        assertTrue(plan.deferredDeletes.isEmpty())
    }

    @Test
    fun `an unreadable record is left alone on both sides`() {
        listOf(old, phone).forEach { mine ->
            val plan = plan(base(old), phoneHas(mine), server(unreadable = setOf("t")))

            plan.assertQuiet()
            assertEquals(mine, plan.localAfter["t"])
            assertEquals(Canonical.digest(old), plan.baseAfter["t"])
        }

        val closed = plan(base(old), phoneHas(), server(unreadable = setOf("t")), closed = setOf("t"))
        closed.assertQuiet()
        assertEquals(setOf("t"), closed.deferredDeletes)
        assertNull(closed.localAfter["t"])
    }

    @Test
    fun `a second sync writes nothing when the server kept what was uploaded`() {
        val first = plan(base(old), phoneHas(phone), server(old))
        val next = SyncBase(first.baseAfter.mapValues { BaseEntry(it.value, 2.0) })

        plan(next, first.localAfter, server(first.uploads.getValue("t"))).assertQuiet()
    }

    @Test
    fun `desktop sending its old address back is taken, not fought over`() {
        val first = plan(base(old), phoneHas(phone), server(old))
        val afterUpload = SyncBase(first.baseAfter.mapValues { BaseEntry(it.value, 2.0) })

        val second = plan(afterUpload, first.localAfter, server(old))
        second.assertQuiet()
        assertEquals(old, second.localAfter["t"])

        val afterReply = SyncBase(second.baseAfter.mapValues { BaseEntry(it.value, 3.0) })
        plan(afterReply, second.localAfter, server(old)).assertQuiet()
    }

    @Test
    fun `the base survives being stored, and a damaged one is no base`() {
        val base = SyncBase(mapOf("t" to BaseEntry("abc", 1700000100.12)), 1700000100.12)

        assertEquals(base, SyncBaseCodec.decode(SyncBaseCodec.encode(base)))
        assertNull(SyncBaseCodec.decode("{"))
        assertNull(SyncBaseCodec.decode(null))
    }
}
