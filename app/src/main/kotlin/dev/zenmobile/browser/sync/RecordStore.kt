package dev.zenmobile.browser.sync

import dev.zenmobile.browser.model.writeWhole
import dev.zenmobile.sync.ZenSnapshot
import dev.zenmobile.sync.ZenTab
import dev.zenmobile.sync.ZenWire
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** What the phone knows of the computer's side since it last looked there. */
data class Known(
    /** The computer's records, by id. */
    val records: Map<String, JSONObject> = emptyMap(),
    /** Tabs that were in use here when the computer sent them elsewhere: the address each still has to leave, by id. */
    val late: Map<String, String> = emptyMap(),
    /**
     * Ordinary tabs the phone sent elsewhere: the addresses the computer may still be at, by id. When
     * it answers with one of them, it hasn't gone anywhere: it only didn't follow.
     */
    val over: Map<String, Set<String>> = emptyMap(),
    /** What is being written, by id: should the answer get lost, it isn't known whether it arrived. */
    val sent: Map<String, JSONObject> = emptyMap(),
    /**
     * Containers seen in the account the phone is signed in to now. Firefox's own have the same ids in
     * every account: one may have deleted what another still uses.
     */
    val containers: Set<String> = emptySet(),
) {
    /** After [written] got to the server. */
    fun wrote(written: Map<String, JSONObject>): Known {
        val over = over.toMutableMap()
        val late = late.toMutableMap()
        written.forEach { (id, record) ->
            val tab = ZenWire.decode(record) as? ZenTab
            val was = (records[id]?.let(ZenWire::decode) as? ZenTab)?.takeIf { it.isNormalTab }?.url
            if (tab == null || !tab.isNormalTab) {
                over -= id
            } else if (was != null && was != tab.url) {
                late -= id
                over[id] = shortened(over[id].orEmpty() + was - tab.url)
            }
        }
        val (deleted, live) = written.entries.partition { ZenWire.isTombstone(it.value) }
        return copy(records = records - deleted.map { it.key }.toSet() + live.associate { it.toPair() }, late, over)
    }

    /** The first one is where the computer most likely is: it may be asleep while the user goes far here. */
    private fun shortened(addresses: Set<String>): Set<String> =
        if (addresses.size <= MAX_OVER) addresses else addresses.take(1).toSet() + addresses.toList().takeLast(MAX_OVER - 1)

    /** What was [sent] and is there [now] did arrive; nothing else of it did. */
    internal fun arrived(now: ZenSnapshot): Known =
        wrote(sent.filter { (id, record) -> if (ZenWire.isTombstone(record)) id in now.tombstones else shows(id, record, now) }).copy(sent = emptyMap())

    /** Whether what was changed in [record] is there. The computer may have given it its own title and icon since. */
    private fun shows(
        id: String,
        record: JSONObject,
        now: ZenSnapshot,
    ): Boolean {
        val there = now.cleartexts[id]?.optJSONObject("data") ?: return false
        val was = records[id]?.optJSONObject("data") ?: return true
        val mine = record.getJSONObject("data")

        fun value(
            data: JSONObject,
            name: String,
        ): Any? = data.opt(name).takeIf { it != JSONObject.NULL }.let { if (it is JSONArray) it.toString() else it }
        return CHANGED.all { value(mine, it) == value(was, it) || value(mine, it) == value(there, it) }
    }

    private companion object {
        const val MAX_OVER = 20

        /** What the phone changes in a record, but for what the computer finds out itself. */
        val CHANGED = listOf("url", "essential", "pinned", "workspaceUuid", "folderId", "staticLabel", "tabs", "gridType")
    }
}

/** Keeps [Known] in one file. */
class RecordStore(private val file: File) {
    /** Knows nothing when there is no file or it is unreadable: then everything counts as new. */
    fun read(): Known =
        runCatching {
            val json = JSONObject(file.readText())
            val late = json.getJSONObject("late")
            val over = json.optJSONObject("over") ?: JSONObject()
            Known(
                records(json.getJSONObject("records")),
                late.keys().asSequence().associateWith(late::getString),
                over.keys().asSequence().associateWith { id -> over.getJSONArray(id).let { list -> (0 until list.length()).map(list::getString).toSet() } },
                records(json.optJSONObject("sent") ?: JSONObject()),
                (json.optJSONArray("containers") ?: JSONArray()).let { list -> (0 until list.length()).map(list::getString).toSet() },
            )
        }.getOrDefault(Known())

    private fun records(json: JSONObject): Map<String, JSONObject> = json.keys().asSequence().associateWith(json::getJSONObject)

    /** Returns whether it was saved. */
    fun write(known: Known): Boolean =
        writeWhole(
            file,
            JSONObject()
                .put("records", JSONObject(known.records))
                .put("late", JSONObject(known.late))
                .put("over", JSONObject(known.over.mapValues { JSONArray(it.value) }))
                .put("sent", JSONObject(known.sent))
                .put("containers", JSONArray(known.containers))
                .toString(),
        )
}
