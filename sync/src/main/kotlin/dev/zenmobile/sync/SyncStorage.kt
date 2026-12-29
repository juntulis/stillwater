/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package dev.zenmobile.sync

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.util.Locale

/** One stored record (BSO): its id, encrypted envelope, and server timestamp (seconds). */
data class StoredRecord(
    val id: String,
    val payload: String,
    val modified: Double,
)

/** A complete read of a collection, and the collection's last-modified timestamp. */
data class CollectionRead(
    val records: List<StoredRecord>,
    val lastModified: Double?,
)

/** Outcome of a conditional write. */
sealed interface PutResult {
    data class Ok(val modified: Double) : PutResult

    /** 412: the record changed on the server since it was read; [current] is its timestamp. */
    data class Conflict(val current: Double?) : PutResult
}

/** The subset of Sync 1.5 storage this app uses. Blocking; never call on the main thread. */
interface SyncStorage {
    /** When each collection last changed, by its name. One small request, whatever the collections hold. */
    fun modified(): Map<String, Double>

    /** How many records each collection has, by its name. */
    fun counts(): Map<String, Int>

    /**
     * Every record of [collection] (paged); empty when the collection doesn't exist. Never returns
     * part of a collection: a read that can't be completed throws [SyncError]. With [newer], only the
     * records written after that server time. With [newest], no more than about so many, those written last.
     */
    fun readAll(
        collection: String,
        newer: Double? = null,
        newest: Int? = null,
    ): CollectionRead

    /** One record, or null when it doesn't exist. */
    fun read(
        collection: String,
        id: String,
    ): StoredRecord?

    /**
     * Writes one record, only if its server timestamp is not newer than [ifUnmodifiedSince]
     * ([CREATE_ONLY] = only if the server has no such record). There is no unconditional write.
     */
    fun write(
        collection: String,
        id: String,
        payload: String,
        ifUnmodifiedSince: Double,
        ttl: Int? = null,
    ): PutResult

    companion object {
        const val CREATE_ONLY = 0.0
    }
}

/** Server timestamps as the Sync headers carry them: decimal seconds with two places. */
fun formatSyncTimestamp(seconds: Double): String = String.format(Locale.ROOT, "%.2f", seconds)

/** One HTTP request/response; the seam tests replace. */
class SyncHttpRequest(
    val method: String,
    val url: URL,
    val headers: Map<String, String>,
    val body: ByteArray?,
)

class SyncHttpResponse(
    val status: Int,
    /** Lowercased names. */
    val headers: Map<String, String>,
    val body: ByteArray,
) {
    fun header(name: String): String? = headers[name.lowercase()]
}

fun interface SyncHttpTransport {
    fun execute(request: SyncHttpRequest): SyncHttpResponse
}

/** Passes requests on, and remembers how long the servers asked to be left alone. */
class PoliteTransport(
    private val transport: SyncHttpTransport = UrlConnectionTransport(),
    private val clock: () -> Long = System::currentTimeMillis,
) : SyncHttpTransport {
    /** Nothing that can wait should be asked before this, in epoch milliseconds. */
    @Volatile
    var quietUntil = 0L
        private set

    override fun execute(request: SyncHttpRequest): SyncHttpResponse {
        val response = transport.execute(request)
        val seconds = PAUSES.mapNotNull { response.header(it)?.trim()?.toLongOrNull() }.maxOrNull()
        if (seconds != null) quietUntil = maxOf(quietUntil, clock() + seconds.coerceIn(0, LONGEST) * 1000)
        return response
    }

    private companion object {
        val PAUSES = listOf("X-Weave-Backoff", "X-Backoff", "Retry-After")

        /** A day, in seconds. */
        const val LONGEST = 86_400L
    }
}

/** What the servers are told is asking. */
const val USER_AGENT = "Stillwater (Android)"

/** Production transport: one HttpURLConnection per request; redirects are never followed. */
class UrlConnectionTransport(
    private val connectTimeoutMs: Int = 30_000,
    private val readTimeoutMs: Int = 60_000,
) : SyncHttpTransport {
    override fun execute(request: SyncHttpRequest): SyncHttpResponse {
        val connection = request.url.openConnection() as HttpURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.requestMethod = request.method
            connection.connectTimeout = connectTimeoutMs
            connection.readTimeout = readTimeoutMs
            // Else Android would name the phone's model, and not the app.
            connection.setRequestProperty("User-Agent", USER_AGENT)
            request.headers.forEach { (name, value) -> connection.setRequestProperty(name, value) }
            request.body?.let { body ->
                connection.doOutput = true
                connection.outputStream.use { it.write(body) }
            }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.use { it.readBytes() } ?: ByteArray(0)
            val headers =
                buildMap {
                    connection.headerFields.forEach { (name: String?, values) ->
                        if (name != null) put(name.lowercase(), values.firstOrNull().orEmpty())
                    }
                }
            return SyncHttpResponse(status, headers, body)
        } finally {
            connection.disconnect()
        }
    }
}

/** [text] as an HTTPS URL, percent-encoding preserved; anything else breaks the protocol. */
internal fun httpsUrl(text: String): URL {
    val uri = runCatching { URI(text) }.getOrNull()
    if (uri == null || !uri.scheme.equals("https", ignoreCase = true) || uri.host.isNullOrEmpty()) {
        throw SyncError.Protocol("insecure sync endpoint")
    }
    return uri.toURL()
}

/** Runs [parse] over a server answer; malformed JSON is a protocol error, not a crash. */
internal inline fun <T> parsing(
    what: String,
    parse: () -> T,
): T =
    try {
        parse()
    } catch (_: JSONException) {
        throw SyncError.Protocol("malformed $what")
    }

/** A non-empty JSON string. Android's `getString` would also turn a number into one; this doesn't. */
internal fun requiredString(
    json: JSONObject,
    key: String,
): String = ZenWire.string(json, key)?.takeIf { it.isNotEmpty() } ?: throw JSONException(key)

/**
 * Sync 1.5 storage over HTTP with Hawk credentials from the token server.
 *
 * @param endpoint The token server's `api_endpoint` (must be HTTPS).
 */
class HttpSyncStorage(
    endpoint: String,
    private val hawkId: String,
    private val hawkKey: ByteArray,
    private val transport: SyncHttpTransport = UrlConnectionTransport(),
) : SyncStorage {
    private val endpoint = httpsUrl(endpoint).toString().trimEnd('/')

    override fun modified(): Map<String, Double> = info("collections") { it.toDouble() }

    override fun counts(): Map<String, Int> = info("collection_counts") { it.toInt() }

    private fun <T> info(
        what: String,
        value: (Number) -> T,
    ): Map<String, T> {
        val response = send("GET", "/info/$what", null, null)
        if (response.status != 200) throw SyncError.Http(response.status)
        return parsing(what) {
            val json = JSONObject(String(response.body, Charsets.UTF_8))
            json.keys().asSequence().associateWith { value(json.opt(it) as? Number ?: throw JSONException(it)) }
        }
    }

    override fun readAll(
        collection: String,
        newer: Double?,
        newest: Int?,
    ): CollectionRead {
        val records = mutableListOf<StoredRecord>()
        var firstModified: String? = null
        var offset: String? = null
        repeat(MAX_PAGES) {
            val query =
                "full=1&limit=$PAGE_SIZE" + (if (newest != null) "&sort=newest" else "") + (newer?.let { "&newer=" + formatSyncTimestamp(it) } ?: "") +
                    (offset?.let { "&offset=" + BsoIds.encode(it) } ?: "")
            // Later pages only count if the collection hasn't changed since the first one.
            val unchanged = if (offset == null) null else firstModified
            val response = send("GET", "/storage/$collection?$query", null, unchanged)
            when (response.status) {
                404 -> if (offset == null) return CollectionRead(emptyList(), null) else throw incomplete(collection)
                412 -> throw SyncError.ChangedWhileReading()
                200 -> Unit
                else -> throw SyncError.Http(response.status)
            }
            val modified = response.header("X-Last-Modified")
            if (offset == null) firstModified = modified else if (modified != firstModified) throw SyncError.ChangedWhileReading()
            records +=
                parsing("$collection page") {
                    val page = JSONArray(String(response.body, Charsets.UTF_8))
                    (0 until page.length()).map { record(page.getJSONObject(it)) }
                }
            val next = response.header("X-Weave-Next-Offset")
            if (next.isNullOrEmpty() || newest != null && records.size >= newest) {
                if (records.distinctBy { it.id }.size != records.size) throw incomplete(collection)
                return CollectionRead(records, firstModified?.toDoubleOrNull())
            }
            // A repeated offset, or no timestamp to pin the pages to: what was read isn't the collection.
            if (next == offset || firstModified == null) throw incomplete(collection)
            offset = next
        }
        throw incomplete(collection)
    }

    override fun read(
        collection: String,
        id: String,
    ): StoredRecord? {
        val response = send("GET", "/storage/$collection/${BsoIds.encode(id)}", null, null)
        return when (response.status) {
            404 -> null
            in 200..299 -> parsing("$collection record") { record(JSONObject(String(response.body, Charsets.UTF_8))) }
            else -> throw SyncError.Http(response.status)
        }
    }

    override fun write(
        collection: String,
        id: String,
        payload: String,
        ifUnmodifiedSince: Double,
        ttl: Int?,
    ): PutResult {
        val body = JSONObject().put("payload", payload).putOpt("ttl", ttl).toString().toByteArray(Charsets.UTF_8)
        val response = send("PUT", "/storage/$collection/${BsoIds.encode(id)}", body, formatSyncTimestamp(ifUnmodifiedSince))
        return when (response.status) {
            412 -> PutResult.Conflict(response.header("X-Last-Modified")?.toDoubleOrNull())
            in 200..299 ->
                PutResult.Ok(
                    response.header("X-Last-Modified")?.toDoubleOrNull()
                        ?: String(response.body, Charsets.UTF_8).trim().toDoubleOrNull()
                        ?: throw SyncError.Protocol("write without a timestamp"),
                )
            else -> throw SyncError.Http(response.status)
        }
    }

    private fun incomplete(collection: String) = SyncError.Protocol("incomplete read of $collection")

    private fun send(
        method: String,
        path: String,
        body: ByteArray?,
        ifUnmodifiedSince: String?,
    ): SyncHttpResponse {
        val url = httpsUrl(endpoint + path)
        // Sign the verbatim request-line resource (percent-encoding preserved).
        val resource = url.path + (url.query?.let { "?$it" } ?: "")
        val hash = body?.let { Hawk.payloadHash(it) }
        val headers =
            buildMap {
                put("Authorization", Hawk.authorization(method, url, resource, hawkId, hawkKey, hash))
                put("Accept", "application/json")
                if (body != null) put("Content-Type", "application/json")
                if (ifUnmodifiedSince != null) put("X-If-Unmodified-Since", ifUnmodifiedSince)
            }
        return transport.execute(SyncHttpRequest(method, url, headers, body))
    }

    private fun record(json: JSONObject) =
        StoredRecord(
            id = requiredString(json, "id"),
            payload = requiredString(json, "payload"),
            modified = (json.opt("modified") as? Number)?.toDouble() ?: throw JSONException("modified"),
        )

    private companion object {
        const val PAGE_SIZE = 2500
        const val MAX_PAGES = 50
    }
}
