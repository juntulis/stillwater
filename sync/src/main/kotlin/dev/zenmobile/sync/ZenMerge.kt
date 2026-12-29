/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package dev.zenmobile.sync

import org.json.JSONObject

/** What one sync does to the server, and what each side holds afterwards. */
data class MergePlan(
    /** Records to write, each on the condition [ZenSnapshot.conditionFor] gives. */
    val uploads: Map<String, JSONObject>,
    /** Records to delete on the server, on the same condition. */
    val tombstones: Set<String>,
    /** Closed here, but not safe to delete on the server yet; tried again on the next sync. */
    val deferredDeletes: Set<String>,
    /** What the phone holds after the sync. */
    val localAfter: Map<String, JSONObject>,
    /** The base entries' digests after the sync, by record id. */
    val baseAfter: Map<String, String>,
)

/**
 * Record-level three-way merge of the phone and the server against the last-synced [SyncBase].
 *
 * - Changed on one side: that side wins.
 * - Changed on both: the server wins. Clocks are never compared.
 * - Closed on one side and changed on the other: the changed record stays.
 * - Only what the user closed here is deleted there. A record that is merely missing here (not
 *   restored yet, or of a kind the phone doesn't show) comes back from the server.
 * - Only an explicit tombstone deletes here. A record that is simply gone from the server (it was
 *   reset, or the account moved to another node) is uploaded again, as desktop does with its own.
 * - While anything on the server is unreadable, nothing is deleted there, and the unreadable
 *   records themselves are left exactly as they are on both sides.
 */
object ZenMerge {
    /**
     * @param local What the phone holds, by record id.
     * @param closed Ids the user closed here since the last sync. Once the plan is carried out,
     *   only its [MergePlan.deferredDeletes] stay in this set. An id that is also in [local] was
     *   opened again and doesn't count as closed.
     */
    fun plan(
        base: SyncBase,
        local: Map<String, JSONObject>,
        closed: Set<String>,
        server: ZenSnapshot,
    ): MergePlan {
        val uploads = linkedMapOf<String, JSONObject>()
        val tombstones = linkedSetOf<String>()
        val deferred = linkedSetOf<String>()
        val localAfter = linkedMapOf<String, JSONObject>()
        val baseAfter = linkedMapOf<String, String>()

        (local.keys + server.cleartexts.keys + base.entries.keys + closed).forEach { id ->
            val mine = local[id]
            val theirs = server.cleartexts[id]
            val synced = base.entries[id]?.digest
            val myDigest = mine?.let(Canonical::digest)
            val theirDigest = theirs?.let(Canonical::digest)

            fun keepMine(record: JSONObject) {
                uploads[id] = record
                localAfter[id] = record
                baseAfter[id] = Canonical.digest(record)
            }

            fun takeTheirs(record: JSONObject) {
                localAfter[id] = record
                baseAfter[id] = Canonical.digest(record)
            }

            when {
                id in server.unreadable -> {
                    if (mine != null) localAfter[id] = mine else if (id in closed) deferred += id
                    if (synced != null) baseAfter[id] = synced
                }
                mine != null && theirs != null ->
                    if (myDigest != synced && theirDigest == synced) keepMine(mine) else takeTheirs(theirs)
                theirs != null ->
                    when {
                        // New from desktop, not closed here, or closed here but changed there since.
                        id !in closed || theirDigest != synced -> takeTheirs(theirs)
                        server.unreadable.isEmpty() -> tombstones += id
                        else -> {
                            deferred += id
                            baseAfter[id] = Canonical.digest(theirs)
                        }
                    }
                mine != null -> {
                    val closedThere = id in server.tombstones && synced != null && myDigest == synced
                    if (!closedThere) keepMine(mine)
                }
            }
        }
        return MergePlan(uploads, tombstones, deferred, localAfter, baseAfter)
    }
}
