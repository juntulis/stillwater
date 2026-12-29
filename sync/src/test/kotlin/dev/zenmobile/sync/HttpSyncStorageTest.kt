/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package dev.zenmobile.sync

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** The storage client against the contract's recorded HTTP exchanges. */
class HttpSyncStorageTest {
    private val requests = mutableListOf<SyncHttpRequest>()

    private fun recording(name: String): JSONObject =
        JSONObject(javaClass.classLoader!!.getResourceAsStream("zen-contract/http/$name.json")!!.bufferedReader().readText())

    /** Answers each request with the recorded response whose path matches, and a body built here. */
    private fun storage(vararg answers: Pair<String, String>): HttpSyncStorage {
        val byPath = answers.associate { (name, body) -> recording(name).let { it.getJSONObject("input").getJSONObject("request").getString("path") to (it to body) } }
        return HttpSyncStorage("https://sync.example.com/1.5/1", "id", ByteArray(32)) { request ->
            requests += request
            val path = request.url.path.removePrefix("/1.5/1") + (request.url.query?.let { "?$it" } ?: "")
            val (rec, body) = byPath[path] ?: error("unexpected request $path")
            val response = rec.getJSONObject("expect").getJSONObject("response")
            val headers = response.getJSONObject("headers").let { h -> h.keys().asSequence().associate { it.lowercase() to h.getString(it) } }
            SyncHttpResponse(response.getInt("status"), headers, body.toByteArray())
        }
    }

    private fun page(vararg ids: String) =
        JSONArray().apply { ids.forEach { put(JSONObject().put("id", it).put("payload", "{}").put("modified", 1700000100.0)) } }.toString()

    @Test
    fun `a full read follows the next-offset header until the last page`() {
        val read = storage("http-get-pagination-page1" to page("a", "b"), "http-get-pagination-page2" to page("c")).readAll(SPACES_COLLECTION)

        assertEquals(listOf("a", "b", "c"), read.records.map { it.id })
        assertEquals(1700000100.0, read.lastModified!!, 0.0)
        assertTrue(requests.all { it.headers["Authorization"]!!.startsWith("Hawk ") })
    }

    @Test
    fun `a stuck offset stops paging, and the part that was read is not passed off as the collection`() {
        val storage = storage("http-get-pagination-page1" to page("a"), "http-get-stuck-offset" to page("b"))

        val error = assertThrows(SyncError.Protocol::class.java) { storage.readAll(SPACES_COLLECTION) }

        assertEquals("incomplete read of spaces", error.message)
        assertEquals(2, requests.size)
    }

    private fun answering(answer: (SyncHttpRequest) -> SyncHttpResponse) =
        HttpSyncStorage("https://sync.example.com/1.5/1", "id", ByteArray(32)) { request ->
            requests += request
            answer(request)
        }

    private fun response(
        status: Int,
        body: String = "",
        vararg headers: Pair<String, String>,
    ) = SyncHttpResponse(status, mapOf(*headers), body.toByteArray())

    @Test
    fun `a collection that never ends is an error, not a partial read`() {
        val storage = answering { response(200, page("r${requests.size}"), "x-last-modified" to "1.00", "x-weave-next-offset" to "${requests.size}") }

        assertThrows(SyncError.Protocol::class.java) { storage.readAll(SPACES_COLLECTION) }
        assertEquals(50, requests.size)
    }

    @Test
    fun `an empty page in the middle does not end the read`() {
        val pages = listOf(page("a") to "1", page() to "2", page("b") to null)
        val storage =
            answering {
                val (body, next) = pages[requests.size - 1]
                response(200, body, *listOfNotNull("x-last-modified" to "5.00", next?.let { "x-weave-next-offset" to it }).toTypedArray())
            }

        assertEquals(listOf("a", "b"), storage.readAll(SPACES_COLLECTION).records.map { it.id })
    }

    @Test
    fun `later pages are pinned to the first, and a change in between is reported`() {
        val storage =
            answering {
                if (requests.size == 1) response(200, page("a"), "x-last-modified" to "5.25", "x-weave-next-offset" to "1") else response(412)
            }

        assertThrows(SyncError.ChangedWhileReading::class.java) { storage.readAll(SPACES_COLLECTION) }
        assertNull(requests[0].headers["X-If-Unmodified-Since"])
        assertEquals("5.25", requests[1].headers["X-If-Unmodified-Since"])
    }

    @Test
    fun `pages that contradict each other are not a complete read`() {
        fun read(
            second: String,
            modified: String,
        ): CollectionRead {
            requests.clear()
            return answering {
                if (requests.size == 1) {
                    response(200, page("a", "b"), "x-last-modified" to "5.00", "x-weave-next-offset" to "2")
                } else {
                    response(200, second, "x-last-modified" to modified)
                }
            }.readAll(SPACES_COLLECTION)
        }

        assertEquals(3, read(page("c"), "5.00").records.size)
        assertThrows(SyncError.ChangedWhileReading::class.java) { read(page("c"), "6.00") }
        assertThrows(SyncError.Protocol::class.java) { read(page("b", "c"), "5.00") }
    }

    @Test
    fun `malformed answers are protocol errors`() {
        val badRecords =
            listOf(
                "{\"id\":1,\"payload\":\"{}\",\"modified\":1.0}",
                "{\"id\":\"\",\"payload\":\"{}\",\"modified\":1.0}",
                "{\"id\":\"a\",\"payload\":{},\"modified\":1.0}",
                "{\"id\":\"a\",\"payload\":\"\",\"modified\":1.0}",
                "{\"id\":\"a\",\"payload\":\"{}\",\"modified\":\"1.0\"}",
            ).map { "[$it]" }
        (listOf("<html>", "[{\"id\":\"a\"}]", "[1]", "{}") + badRecords).forEach { body ->
            assertThrows(body, SyncError.Protocol::class.java) { answering { response(200, body) }.readAll(SPACES_COLLECTION) }
        }
        assertThrows(SyncError.Http::class.java) { answering { response(206, page("a")) }.readAll(SPACES_COLLECTION) }
        assertThrows(SyncError.Protocol::class.java) { answering { response(200, "ok") }.write(SPACES_COLLECTION, "a", "{}", 1.0) }
    }

    @Test
    fun `collections are told apart by when they changed and how much they hold`() {
        assertEquals(mapOf("spaces" to 1.25, "meta" to 3.0), answering { response(200, "{\"spaces\":1.25,\"meta\":3}") }.modified())
        assertEquals("/1.5/1/info/collections", requests.last().url.path)
        assertEquals(mapOf("clients" to 2), answering { response(200, "{\"clients\":2}") }.counts())
        assertEquals("/1.5/1/info/collection_counts", requests.last().url.path)
        listOf("[]", "<html>", "{\"spaces\":\"1\"}").forEach { body ->
            assertThrows(body, SyncError.Protocol::class.java) { answering { response(200, body) }.modified() }
        }
        assertThrows(SyncError.Http::class.java) { answering { response(503) }.modified() }
    }

    @Test
    fun `a new record is written only if the server has none`() {
        val storage = answering { response(200, "7.00") }

        assertEquals(PutResult.Ok(7.0), storage.write(SPACES_COLLECTION, "a", "{}", SyncStorage.CREATE_ONLY))
        assertEquals("0.00", requests.single().headers["X-If-Unmodified-Since"])
    }

    @Test
    fun `a conditional write that lost the race reports the current timestamp`() {
        val result = storage("http-put-412" to "").write(SPACES_COLLECTION, "{abc}", "{}", ifUnmodifiedSince = 1700000000.0)

        assertEquals(PutResult.Conflict(1700000100.12), result)
        assertEquals("1700000000.00", requests.single().headers["X-If-Unmodified-Since"])
        assertTrue(requests.single().headers["Authorization"]!!.contains("hash=\""))
    }

    @Test
    fun `a non-HTTPS endpoint is refused before any request`() {
        try {
            HttpSyncStorage("http://sync.example.com/1.5/1", "id", ByteArray(32)) { error("must not send") }
            fail("expected a refusal")
        } catch (e: SyncError.Protocol) {
            assertEquals("insecure sync endpoint", e.message)
        }
    }
}
