/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package dev.zenmobile.sync

import org.json.JSONArray
import org.json.JSONObject
import java.util.Base64

/**
 * An in-memory Firefox Sync: a token server and a Sync 1.5 storage node in one HTTP transport.
 * Records are stored encrypted with test keys, exactly as Zen desktop would leave them; reads
 * page, writes honour `X-If-Unmodified-Since` (412), and every request is recorded.
 */
class FakeSyncServer(
    /** Whether `crypto/keys` exists (an account that has synced before). */
    var hasKeys: Boolean = true,
    /** Records per page, to exercise paging. */
    private val pageSize: Int = 1000,
) : SyncHttpTransport {
    /** The `spaces` engine version `meta/global` declares, as JSON (null: no `meta/global`). */
    var engineVersion: Any? = null

    /** Desktop's synced normal-tab preference; null means no capability advertised. */
    var normalTabsPref: Boolean? = null

    /** The application whose `prefs` record this is, and whether it can be decrypted. */
    var prefsId = "e2VjODAzMGY3LWMyMGEtNDY0Zi05YjBlLTEzYTNhOWU5NzM4NH0="
    var damagedPrefs = false

    /** When `crypto/keys` and `prefs` last changed. */
    var keysModified = 1.0
    var prefsModified = 1.0
    var clientsModified = 1.0
    var metaModified = 1.0

    /** Runs when `crypto/keys` was given out. */
    var afterKeys: () -> Unit = {}

    /** Runs when a page of `spaces` was given out. */
    var afterPage: () -> Unit = {}

    /** The records of `clients` written here, decrypted, by id; and for how long each was to be kept. */
    val clients = linkedMapOf<String, JSONObject>()
    val clientsTtl = mutableMapOf<String, Int>()

    /** Devices in the `clients` collection; null: the server doesn't count records. */
    var devices: Int? = 1

    /** The storage credentials handed out so far stop working. */
    fun expire() {
        session++
    }

    private var session = 1

    /** Added to every answer. */
    var extraHeaders = emptyMap<String, String>()

    val syncKey = KeyBundle(ByteArray(32) { 1 }, ByteArray(32) { 2 })
    val collectionKey = KeyBundle(ByteArray(32) { 3 }, ByteArray(32) { 4 })
    val prefsKey = KeyBundle(ByteArray(32) { 5 }, ByteArray(32) { 6 })

    /** The account credentials Fenix would hand over. */
    val credentials =
        SyncCredentials(
            // What Fenix's account gives: the token server's base, without the Sync path.
            tokenServerUrl = "https://token.example.com",
            accessToken = "access-token",
            keyId = "1700000000000-abc",
            scopedKey = Base64.getUrlEncoder().withoutPadding().encodeToString(syncKey.encryptionKey + syncKey.hmacKey),
        )

    private data class Stored(val payload: String, val modified: Double)

    private val spaces = linkedMapOf<String, Stored>()

    /** What Firefox itself keeps, by collection; and what `meta/global` says about each. */
    private val saved = mutableMapOf<String, LinkedHashMap<String, Stored>>()
    val engines = mutableMapOf<String, JSONObject>()
    private var clock = 1700000000.0

    /** When `spaces` last changed. */
    private val changed: Double get() = spaces.values.maxOfOrNull { it.modified } ?: clock
    val requests = mutableListOf<SyncHttpRequest>()

    /** Desktop writes: put a record's cleartext as Zen would. */
    fun put(cleartext: JSONObject) {
        clock += 1
        spaces[cleartext.getString("id")] = Stored(RecordCrypto.encrypt(cleartext.toString().toByteArray(), collectionKey), clock)
    }

    /** A record stored under [id] exactly as given, readable or not. */
    fun putRaw(
        id: String,
        payload: String,
    ) {
        clock += 1
        spaces[id] = Stored(payload, clock)
    }

    /** Desktop deletes: an encrypted tombstone. */
    fun delete(id: String) = put(ZenWire.tombstone(id))

    /** Firefox writes a record of its own, readable or not. */
    fun save(
        collection: String,
        record: JSONObject,
        readable: Boolean = true,
    ) {
        clock += 1
        val payload = if (readable) RecordCrypto.encrypt(record.toString().toByteArray(), keyOf(collection)) else "{}"
        saved.getOrPut(collection) { linkedMapOf() }[record.getString("id")] = Stored(payload, clock)
    }

    /** Firefox starts a collection over, or gives it up if there is no new [syncId]. */
    fun restart(
        collection: String,
        syncId: String?,
        version: Int = 1,
    ) {
        saved -= collection
        if (syncId == null) engines -= collection else engines[collection] = JSONObject().put("version", version).put("syncID", syncId)
        metaModified++
    }

    /** Passwords have a key of their own here. */
    private fun keyOf(collection: String) = if (collection == "passwords") prefsKey else collectionKey

    /** The decrypted cleartext stored under [id], or null. */
    fun cleartext(id: String): JSONObject? = spaces[id]?.let { JSONObject(String(RecordCrypto.decrypt(it.payload, collectionKey))) }

    fun ids(): Set<String> = spaces.keys

    /** Desktop starts over: nothing is left, not even what was deleted. */
    fun wipe() {
        clock += 1
        spaces.clear()
        metaModified++
    }

    val writes: List<SyncHttpRequest> get() = requests.filter { it.method != "GET" }

    override fun execute(request: SyncHttpRequest): SyncHttpResponse = answer(request).let { SyncHttpResponse(it.status, it.headers + extraHeaders, it.body) }

    private fun answer(request: SyncHttpRequest): SyncHttpResponse {
        requests += request
        val path = request.url.path
        if (request.url.host == "token.example.com") {
            // Like the real token server: only the Sync 1.5 path answers.
            if (path != "/1.0/sync/1.5") return json(404, JSONObject())
            if (request.headers["Authorization"] != "Bearer access-token") return json(401, JSONObject())
            return json(
                200,
                JSONObject().put("id", "hawk-id-$session").put("key", "hawk-key").put("uid", 1).put("api_endpoint", "https://storage.example.com/1.5/1").put("duration", 3600),
            )
        }
        val authorization = request.headers["Authorization"]!!
        require(authorization.startsWith("Hawk id=\"hawk-id-"))
        if (!authorization.startsWith("Hawk id=\"hawk-id-$session\"")) return json(401, JSONObject())
        val resource = path.removePrefix("/1.5/1")
        return when {
            resource == "/info/collections" -> {
                val times = JSONObject().put("history", clock + 1)
                if (hasKeys) times.put("crypto", keysModified)
                if (devices != null) times.put("clients", clientsModified)
                if (engineVersion != null) times.put("meta", metaModified)
                if (normalTabsPref != null) times.put("prefs", prefsModified)
                if (spaces.isNotEmpty()) times.put(SPACES_COLLECTION, changed)
                saved.forEach { (collection, records) -> times.put(collection, records.values.maxOf { it.modified }) }
                json(200, times)
            }
            resource == "/info/collection_counts" && devices != null -> json(200, JSONObject().put("clients", devices))
            resource == "/storage/crypto/keys" && request.method == "GET" -> {
                if (!hasKeys) return SyncHttpResponse(404, emptyMap(), ByteArray(0))
                val keys =
                    JSONObject().put("id", "keys").put(
                        "default",
                        JSONArray().put(b64(collectionKey.encryptionKey)).put(b64(collectionKey.hmacKey)),
                    )
                val own = JSONArray().put(b64(prefsKey.encryptionKey)).put(b64(prefsKey.hmacKey))
                keys.put("collections", JSONObject().put("prefs", own).put("passwords", own))
                json(200, JSONObject().put("id", "keys").put("payload", RecordCrypto.encrypt(keys.toString().toByteArray(), syncKey)).put("modified", 1.0))
                    .also { afterKeys() }
            }
            resource == "/storage/meta/global" && request.method == "GET" -> {
                val version = engineVersion ?: return SyncHttpResponse(404, emptyMap(), ByteArray(0))
                val meta = JSONObject().put("engines", JSONObject(engines as Map<*, *>).put(SPACES_COLLECTION, JSONObject().put("version", version)))
                json(200, JSONObject().put("id", "global").put("payload", meta.toString()).put("modified", 1.0))
            }
            resource == "/storage/prefs/${BsoIds.encode(prefsId)}" && request.method == "GET" -> {
                val value = JSONObject().apply { normalTabsPref?.let { put("zen.spaces-sync.normal-tabs", it) } }
                val prefs = JSONObject().put("id", prefsId).put("value", value)
                val payload = if (damagedPrefs) "{}" else RecordCrypto.encrypt(prefs.toString().toByteArray(), prefsKey)
                json(200, JSONObject().put("id", prefsId).put("modified", 1.0).put("payload", payload))
            }
            resource.startsWith("/storage/clients/") -> client(resource.removePrefix("/storage/clients/"), request)
            resource == "/storage/$SPACES_COLLECTION" && request.method == "GET" -> page(request, spaces, changed).also { afterPage() }
            resource.startsWith("/storage/$SPACES_COLLECTION/") && request.method == "PUT" -> write(resource, request)
            resource.removePrefix("/storage/") in saved && request.method == "GET" ->
                saved.getValue(resource.removePrefix("/storage/")).let { records -> page(request, records, records.values.maxOf { it.modified }) }
            else -> SyncHttpResponse(404, emptyMap(), ByteArray(0))
        }
    }

    private fun client(
        id: String,
        request: SyncHttpRequest,
    ): SyncHttpResponse {
        if (request.method == "GET") {
            val record = clients[id] ?: return SyncHttpResponse(404, emptyMap(), ByteArray(0))
            val payload = RecordCrypto.encrypt(record.toString().toByteArray(), collectionKey)
            return json(200, JSONObject().put("id", id).put("payload", payload).put("modified", clientsModified))
        }
        val body = JSONObject(String(request.body!!))
        clients[id] = JSONObject(String(RecordCrypto.decrypt(body.getString("payload"), collectionKey)))
        clientsTtl[id] = body.getInt("ttl")
        clientsModified++
        return SyncHttpResponse(200, mapOf("x-last-modified" to formatSyncTimestamp(clientsModified)), ByteArray(0))
    }

    private fun page(
        request: SyncHttpRequest,
        records: Map<String, Stored>,
        changed: Double,
    ): SyncHttpResponse {
        val query = request.url.query.orEmpty()
        val condition = request.headers["X-If-Unmodified-Since"]
        if (condition != null && changed > condition.toDouble()) return SyncHttpResponse(412, emptyMap(), ByteArray(0))
        if (records.isEmpty()) return SyncHttpResponse(404, emptyMap(), ByteArray(0))
        val offset = Regex("offset=(\\d+)").find(query)?.groupValues?.get(1)?.toInt() ?: 0
        val newer = Regex("newer=([0-9.]+)").find(query)?.groupValues?.get(1)?.toDouble() ?: 0.0
        val all = records.entries.filter { it.value.modified > newer }.let { some -> if ("sort=newest" in query) some.sortedByDescending { it.value.modified } else some }
        val slice = all.drop(offset).take(pageSize)
        val body = JSONArray()
        slice.forEach { (id, stored) -> body.put(JSONObject().put("id", id).put("payload", stored.payload).put("modified", stored.modified)) }
        val headers = mutableMapOf("x-last-modified" to formatSyncTimestamp(changed))
        if (offset + pageSize < all.size) headers["x-weave-next-offset"] = (offset + pageSize).toString()
        return SyncHttpResponse(200, headers, body.toString().toByteArray())
    }

    private fun write(
        resource: String,
        request: SyncHttpRequest,
    ): SyncHttpResponse {
        val id = java.net.URLDecoder.decode(resource.removePrefix("/storage/$SPACES_COLLECTION/"), "UTF-8")
        request.headers["X-If-Unmodified-Since"]?.toDouble()?.let { condition ->
            val current = spaces[id]?.modified ?: 0.0
            if (current > condition) {
                return SyncHttpResponse(412, mapOf("x-last-modified" to formatSyncTimestamp(current)), ByteArray(0))
            }
        }
        clock += 1
        spaces[id] = Stored(JSONObject(String(request.body!!)).getString("payload"), clock)
        return SyncHttpResponse(200, mapOf("x-last-modified" to formatSyncTimestamp(clock)), formatSyncTimestamp(clock).toByteArray())
    }

    private fun json(
        status: Int,
        body: JSONObject,
    ) = SyncHttpResponse(status, emptyMap(), body.toString().toByteArray())

    private fun b64(bytes: ByteArray) = Base64.getEncoder().encodeToString(bytes)
}

/** Builders for desktop-shaped records in tests. */
object ZenRecords {
    fun space(
        uuid: String,
        name: String,
        icon: String = "💼",
        children: List<String> = emptyList(),
        theme: JSONObject? = null,
    ) = ZenWire.cleartext(
        uuid,
        "space",
        JSONObject().put("uuid", uuid).put("name", name).put("icon", icon).put("children", JSONArray(children)).apply { theme?.let { put("theme", it) } },
    )

    fun pinned(
        tabId: String,
        url: String,
        space: String,
        title: String = url,
        folder: String? = null,
        staticLabel: String? = null,
    ) = ZenWire.cleartext(
        tabId,
        "tab",
        JSONObject().put("tabId", tabId).put("url", url).put("title", title).put("pinned", true).put("essential", false)
            .put("workspaceUuid", space).apply {
                folder?.let { put("folderId", it) }
                staticLabel?.let { put("staticLabel", it) }
            },
    )

    fun essential(
        tabId: String,
        url: String,
        title: String = url,
    ) = ZenWire.cleartext(
        tabId,
        "tab",
        JSONObject().put("tabId", tabId).put("url", url).put("title", title).put("pinned", true).put("essential", true).put("workspaceUuid", JSONObject.NULL),
    )

    fun normal(
        tabId: String,
        url: String,
        space: String,
    ) = ZenWire.cleartext(tabId, "tab", JSONObject().put("tabId", tabId).put("url", url).put("pinned", false).put("workspaceUuid", space))

    fun folder(
        folderId: String,
        name: String,
        space: String,
        children: List<String> = emptyList(),
        parent: String? = null,
    ) = ZenWire.cleartext(
        folderId,
        "folder",
        JSONObject().put("folderId", folderId).put("name", name).put("icon", "📁").put("workspaceUuid", space).put("children", JSONArray(children))
            .apply { parent?.let { put("parentFolderId", it) } },
    )

    fun layout(
        spaces: List<String>,
        essentials: Map<String, List<String>> = emptyMap(),
    ) = ZenWire.cleartext(
        LAYOUT_RECORD_ID,
        "layout",
        JSONObject().put("spaces", JSONArray(spaces)).put("essentials", JSONObject().apply { essentials.forEach { (k, v) -> put(k, JSONArray(v)) } }),
    )
}
