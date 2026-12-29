/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package dev.zenmobile.sync

import org.json.JSONArray
import org.json.JSONObject

/**
 * What a record looked like at the last successful sync: a digest of its cleartext and its server
 * timestamp. Comparing against it tells which side changed since then.
 */
data class BaseEntry(
    val digest: String,
    val serverModified: Double,
)

/**
 * The last-synced state of the `spaces` collection, kept apart from the user's data.
 *
 * @property entries Record id -> its state at the last sync.
 * @property collectionModified The collection's server timestamp at the last sync.
 */
data class SyncBase(
    val entries: Map<String, BaseEntry> = emptyMap(),
    val collectionModified: Double? = null,
)

/** [SyncBase] as text, for storing on the phone. */
object SyncBaseCodec {
    fun encode(base: SyncBase): String {
        val entries = JSONObject()
        base.entries.forEach { (id, entry) -> entries.put(id, JSONObject().put("d", entry.digest).put("m", entry.serverModified)) }
        return JSONObject()
            .put("entries", entries)
            .apply { base.collectionModified?.let { put("collectionModified", it) } }
            .toString()
    }

    /** Null when there is no usable base: the next sync is then a first connection. */
    fun decode(raw: String?): SyncBase? {
        if (raw == null) return null
        return runCatching {
            val json = JSONObject(raw)
            val entries = json.getJSONObject("entries")
            SyncBase(
                entries =
                    entries.keys().asSequence().associateWith { id ->
                        entries.getJSONObject(id).let { BaseEntry(it.getString("d"), it.getDouble("m")) }
                    },
                collectionModified = if (json.has("collectionModified")) json.getDouble("collectionModified") else null,
            )
        }.getOrNull()
    }
}

/** Order-independent digests of cleartext JSON, so "unchanged" survives key reordering. */
object Canonical {
    fun digest(json: JSONObject): String = RecordCrypto.hex(RecordCrypto.sha256(canonical(json).toByteArray(Charsets.UTF_8)))

    private fun canonical(value: Any?): String =
        when (value) {
            null, JSONObject.NULL -> "null"
            is JSONObject ->
                value.keys().asSequence().sorted().joinToString(",", "{", "}") { JSONObject.quote(it) + ":" + canonical(value.opt(it)) }
            is JSONArray -> (0 until value.length()).joinToString(",", "[", "]") { canonical(value.opt(it)) }
            is String -> JSONObject.quote(value)
            is Number -> if (value.toDouble() == value.toLong().toDouble()) value.toLong().toString() else value.toDouble().toString()
            else -> value.toString()
        }
}
