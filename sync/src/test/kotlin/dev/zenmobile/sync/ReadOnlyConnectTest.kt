/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package dev.zenmobile.sync

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/** Reading (only reading) what desktop has. */
class ReadOnlyConnectTest {
    private val server = FakeSyncServer(pageSize = 2)
    private val signedIn = ZenAccount { server.credentials }

    private fun check(account: ZenAccount = signedIn) = runBlocking { ZenSyncCheck.run(account, server) }

    private fun failure(status: ZenSyncStatus) = (status as ZenSyncStatus.Failed).reason

    private fun desktop() {
        server.put(ZenRecords.space("s1", "Work", children = listOf("t1")))
        server.put(ZenRecords.space("s2", "Home"))
        server.put(ZenRecords.pinned("t1", "https://mail.example", "s1"))
        server.put(ZenRecords.pinned("t2", "https://docs.example", "s2"))
        server.put(ZenRecords.essential("e1", "https://music.example"))
        server.put(ZenRecords.normal("n1", "https://news.example", "s1"))
        server.put(ZenRecords.folder("f1", "Docs", "s1"))
        server.put(ZenRecords.layout(listOf("s1", "s2"), mapOf("default" to listOf("e1"))))
    }

    @Test
    fun `GIVEN signed in WHEN desktop has Spaces THEN their counts are shown, across pages, with ordinary tabs apart`() {
        desktop()

        assertEquals(ZenSyncStatus.Connected(ZenSummary(spaces = 2, normalTabs = 1, pinnedTabs = 2, essentials = 1, folders = 1)), check())
    }

    @Test
    fun `THEN nothing is ever written`() {
        desktop()
        check()

        assertTrue(server.writes.isEmpty())
    }

    @Test
    fun `GIVEN signed out THEN the status asks to sign in, without contacting the server`() {
        assertEquals(ZenSyncStatus.SignedOut, check(ZenAccount { null }))
        assertTrue(server.requests.isEmpty())
    }

    @Test
    fun `GIVEN the account has no Sync keys THEN that is reported, and nothing is created`() {
        server.hasKeys = false
        desktop()

        assertEquals(ZenSyncStatus.Reason.KeysMissing, failure(check()))
        assertTrue(server.writes.isEmpty())
    }

    @Test
    fun `GIVEN desktop hasn't synced Spaces THEN the status says so`() {
        assertEquals(ZenSyncStatus.NothingFromDesktop, check())
    }

    @Test
    fun `GIVEN records that can't be read THEN they are counted, not reported as nothing`() {
        server.putRaw("x", "{}")

        assertEquals(ZenSyncStatus.Connected(ZenSummary(0, 0, 0, 0, 0, unreadable = 1)), check())
    }

    @Test
    fun `GIVEN only deletions THEN desktop has synced before`() {
        server.delete("t1")

        assertEquals(ZenSyncStatus.Connected(ZenSummary(0, 0, 0, 0, 0)), check())
    }

    @Test
    fun `GIVEN no network THEN a network problem is reported`() {
        val offline = SyncHttpTransport { throw IOException("offline") }

        assertEquals(ZenSyncStatus.Reason.Network, failure(runBlocking { ZenSyncCheck.run(signedIn, offline) }))
    }

    @Test
    fun `GIVEN Firefox signed out on the server side THEN sign-in is asked for`() {
        val expired = ZenAccount { server.credentials.let { SyncCredentials(it.tokenServerUrl, "expired", it.keyId, it.scopedKey) } }

        assertEquals(ZenSyncStatus.Reason.SignIn, failure(check(expired)))
    }

    @Test
    fun `GIVEN signed in without the password THEN sign-in is asked for, without contacting the server`() {
        assertEquals(ZenSyncStatus.Reason.SignIn, failure(check(ZenAccount { throw SyncError.KeyNotGiven() })))
        assertTrue(server.requests.isEmpty())
    }

    @Test
    fun `WHEN the token server refuses THEN only its own short word is kept`() {
        fun refusal(body: String) = ZenConnection.refusal(body.toByteArray())
        assertEquals("invalid-credentials", refusal("""{"status":"invalid-credentials","errors":[]}"""))
        listOf("", "ne JSON", "{}", """{"status":"Kitas tekstas 123"}""").forEach { assertNull(it, refusal(it)) }
    }
}
