package dev.zenmobile.browser.sync

import dev.zenmobile.sync.ZenSnapshot
import dev.zenmobile.sync.ZenSplit
import dev.zenmobile.sync.ZenTab
import dev.zenmobile.sync.ZenWire
import org.json.JSONObject

/** What the user is told before the phone begins to change something on the computer. */
class Proposal(
    /** Whether desktop syncs its ordinary tabs; null when it doesn't say, so the user has to. */
    val openTabs: Boolean?,
    /** What would happen there at once with only pinned tabs and Essentials sent. */
    val pinned: SendingPlan,
    /** The same with ordinary tabs too. */
    val all: SendingPlan,
    /** Everything the computer has could be read: only then may the phone forget its own. */
    val complete: Boolean,
)

/** What happens on the computer, as names of tabs. */
data class SendingPlan(
    val closed: List<String>,
    val opened: List<String>,
    val changed: List<String>,
    /** Shown side by side from then on, each with the names of its tabs. */
    val split: List<String> = emptyList(),
    /** Not shown side by side any more; the tabs stay. */
    val parted: List<String> = emptyList(),
) {
    companion object {
        /** What writing [records] over [there] does. */
        fun of(
            records: Map<String, JSONObject>,
            there: ZenSnapshot,
        ): SendingPlan {
            val (deleted, live) = records.keys.partition { ZenWire.isTombstone(records.getValue(it)) }
            val (changed, opened) = live.partition { it in there.cleartexts }

            fun name(record: JSONObject?): String? = (record?.let(ZenWire::decode) as? ZenTab)?.let { it.staticLabel ?: it.title?.ifBlank { null } ?: it.url }

            fun names(
                ids: List<String>,
                from: Map<String, JSONObject>,
            ) = ids.mapNotNull { name(from[it]) }

            fun splits(
                ids: List<String>,
                from: Map<String, JSONObject>,
            ) = ids.mapNotNull { id ->
                (from[id]?.let(ZenWire::decode) as? ZenSplit)?.tabs?.joinToString(" | ") { name(there.cleartexts[it]) ?: name(records[it]) ?: "?" }
            }
            return SendingPlan(
                names(deleted, there.cleartexts),
                names(opened, records),
                names(changed, there.cleartexts),
                splits(live, records),
                splits(deleted, there.cleartexts),
            )
        }
    }
}
