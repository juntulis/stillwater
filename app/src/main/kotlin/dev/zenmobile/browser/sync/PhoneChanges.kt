package dev.zenmobile.browser.sync

import dev.zenmobile.browser.model.BrowserState
import dev.zenmobile.browser.model.Container
import dev.zenmobile.browser.model.Grid
import dev.zenmobile.browser.model.MAX_PANES
import dev.zenmobile.browser.model.Place
import dev.zenmobile.browser.model.Split
import dev.zenmobile.browser.model.Tab
import dev.zenmobile.browser.model.splitOf
import dev.zenmobile.browser.pages.Links
import dev.zenmobile.sync.ZenSnapshot
import dev.zenmobile.sync.ZenSplit
import dev.zenmobile.sync.ZenTab
import dev.zenmobile.sync.ZenView
import dev.zenmobile.sync.ZenWire
import org.json.JSONArray
import org.json.JSONObject

/** What of the phone's to send. */
class ToSend(
    /** The phone's state that says so: a split may have a new id in it, see [renewed]. It counts from when this is sent. */
    val state: BrowserState,
    /** Whole records, by id, in the order to write them in. */
    val records: Map<String, JSONObject>,
) {
    /** So many of the first [records] are about splits: written only in part, they would take one apart. */
    val together: Int = records.values.indexOfLast { !ZenWire.isTombstone(it) && ZenWire.decode(it) is ZenSplit } + 1
}

/**
 * What was done on the phone and the computer doesn't know, as far as [view] takes it. To be asked
 * right after [take] with the same view; what hasn't been taken over yet is left out.
 *
 * - Only what the user closed here is deleted there. A tab that is merely missing here deletes nothing.
 * - Records are patched, never made anew: what this app doesn't know about stays in them.
 * - A page that moved by itself (a redirect, a refresh) isn't sent, nor is a title alone: the
 *   computer would answer with its own, and so without end.
 * - Workspaces and folders themselves aren't sent yet. Tabs moved to one that only the phone has, and
 *   those of a workspace deleted here, stay as they are on the computer.
 *
 * [openTabs] is for when desktop itself doesn't say that it syncs ordinary tabs. [except] are tabs
 * that are none of the computer's business. Only with [splits] is it told what is shown side by side here.
 */
fun BrowserState.toSend(
    known: Known,
    view: ZenView,
    openTabs: Boolean = false,
    except: Set<String> = emptySet(),
    splits: Boolean = false,
): ToSend {
    val now = view.snapshot
    val kept = mutableSetOf<String>()
    while (true) {
        val state = if (splits) renewed(known, now, kept) else this
        val records = view.allowed(PhoneChanges(state, known, now, except, splits, kept).run(), openTabs)

        fun tabsOf(record: JSONObject?): List<String> = (record?.let(ZenWire::decode) as? ZenSplit)?.tabs.orEmpty() - now.tombstones
        // Tabs side by side both here and there stay so there until the split that has them here can go there.
        val torn =
            records.filterValues(ZenWire::isTombstone).keys.filter { id ->
                val were = tabsOf(now.cleartexts[id])
                state.splits.values.any { split ->
                    val both = split.tabs.filter(were::contains)
                    both.size > 1 && !tabsOf(records[split.id] ?: now.cleartexts[split.id]).containsAll(both)
                }
            }
        if (torn.isEmpty()) return ToSend(state, records)
        kept += torn
    }
}

/**
 * This state as Zen on the computer can follow it. A split it already has it doesn't take elsewhere,
 * nor does it move a tab that is still in one, and when one gets more tabs it doesn't look at how they
 * are laid out. So a split changed like that gets a new id here: there the old one goes, its tabs move,
 * and a new one comes. Those [kept] stay as they are.
 */
private fun BrowserState.renewed(
    known: Known,
    now: ZenSnapshot,
    kept: Set<String>,
): BrowserState {
    if (splits.isEmpty()) return this
    val there = ZenArrangement(now.records)
    val here = arrangement()
    val stale =
        splits.values.filter { split ->
            val was = there.splits[split.id]
            val place = here[split.tabs.first()]
            if (was == null || split.id in kept || place == null || !there.has(place) || known.records[split.id] !== now.cleartexts[split.id]) return@filter false
            // One that has tabs this app doesn't show can't be made anew without losing them.
            val whole = was.tabs.all { it in tabs || it in closed || it in now.tombstones }
            if (whole && Grid.of(was.gridType) != split.grid && !was.tabs.containsAll(split.tabs)) return@filter true
            was.tabs.any { id ->
                val mine = here[id]
                when {
                    mine == null || id !in there.tabs || !there.has(mine) -> false
                    id in split.tabs -> there.places[id] != mine
                    else -> mine != place || splitOf(id) != null
                }
            }
        }
    if (stale.isEmpty()) return this
    val gone = stale.mapTo(mutableSetOf()) { it.id }
    return copy(splits = splits - gone + stale.map { it.copy(id = BrowserState.newId()) }.associateBy { it.id }, closed = closed + gone)
}

/** After [written] got to the server. */
fun BrowserState.wrote(written: Map<String, JSONObject>): BrowserState {
    val arrived = tabs.values.filter { it.unsent != null && (written[it.id]?.let(ZenWire::decode) as? ZenTab)?.url == it.unsent }
    return copy(
        tabs = tabs + arrived.associate { it.id to it.copy(unsent = null) },
        closed = closed - written.filterValues(ZenWire::isTombstone).keys,
    )
}

private class PhoneChanges(
    private val phone: BrowserState,
    private val known: Known,
    private val now: ZenSnapshot,
    private val except: Set<String>,
    private val splits: Boolean,
    /** Splits there that nothing is to happen to for now. */
    private val kept: Set<String>,
) {
    private val there = ZenArrangement(now.records)
    private val here = phone.arrangement()
    private val closed = phone.closed.filter { it in there.tabs && taken(it) }

    /** Splits there that are none here and that the user did something to: the tabs each goes on with; without any it goes. */
    private val parted: Map<String, List<String>> =
        if (splits) buildMap { there.splits.values.forEach { split -> rest(split)?.let { put(split.id, it) } } } else emptyMap()

    /** Splits that stay there. They say where their tabs are. */
    private val held = there.splits.values.filter { parted[it.id]?.isEmpty() != true }

    /** Tabs whose place here is told. */
    private val placed = mutableSetOf<String>()

    /**
     * What one split needs goes first and together: those there that have its tabs, the tabs, and only
     * then itself. Then what was closed, for that is missed soonest, and the rest.
     */
    fun run(): Map<String, JSONObject> {
        val (gone, less) = parted.entries.partition { it.value.isEmpty() }
        val deleted = (closed + gone.map { it.key }).associateWith(ZenWire::tombstone)
        val tabs = (phone.tabs - except).values.mapNotNull { tab -> (there.tabs[tab.id]?.let { changed(tab, it) } ?: added(tab))?.let { tab.id to it } }.toMap()
        val shown = if (splits) phone.splits.values.mapNotNull { split -> record(split)?.let { split.id to it } } else emptyList()
        return buildMap {
            (less.map { (id, left) -> id to withTabs(id, left) } + shown).forEach { (id, record) ->
                val members = (there.splits[id]?.tabs.orEmpty() + (ZenWire.decode(record) as? ZenSplit)?.tabs.orEmpty()).toSet()
                val before = gone.map { it.key }.filter { there.splits.getValue(it).tabs.any(members::contains) }
                (before + members).forEach { other -> (deleted[other] ?: tabs[other])?.let { put(other, it) } }
                put(id, record)
            }
            putAll(deleted)
            putAll(tabs)
        }
    }

    /** The phone has already taken over what the computer has under this id. */
    private fun taken(id: String): Boolean = known.records[id].let { it != null && it === now.cleartexts[id] }

    /** What a split there that is none here goes on with; null when it stays as it is. */
    private fun rest(split: ZenSplit): List<String>? {
        if (split.id in phone.splits || split.id in kept || !taken(split.id)) return null
        // Tabs that this app doesn't show stay in it.
        val stay = split.tabs.filter { it !in phone.closed && movedTo(it) == null && phone.splitOf(it) == null }
        val closed = split.id in phone.closed
        if (!closed && stay == split.tabs) return null
        // The user took these apart.
        val apart = closed && stay.count(phone.tabs::containsKey) > 1
        val left = (stay - now.tombstones).takeIf { it.size > 1 && !apart }.orEmpty()
        // One isn't deleted while something can't be read; until then its tabs and those meant for another one wait too.
        return left.takeIf { if (it.isEmpty()) now.unreadable.isEmpty() else it != split.tabs }
    }

    /** Where a tab was put here; null when it is there too, or the computer can't put it so. */
    private fun movedTo(id: String): Place? {
        val theirs = there.places[id]
        val mine = here[id]
        // One the phone has no such place for was put elsewhere only here.
        return mine.takeIf { mine != null && theirs != null && mine != theirs && exists(theirs) && there.has(mine) }
    }

    private fun changed(
        tab: Tab,
        was: ZenTab,
    ): JSONObject? {
        if (!taken(tab.id)) return null
        val place = movedTo(tab.id).takeIf { held.none { tab.id in it.tabs } }
        val moved = place?.let(::fields)
        if (moved != null) placed += tab.id
        val open = if (moved != null) place is Place.Open else was.isNormalTab
        val url =
            when {
                !open -> tab.homeUrl
                moved != null && !was.isNormalTab -> tab.url
                else -> tab.unsent
            }
        val fields =
            buildMap {
                moved?.let(::putAll)
                if (url != null && url != was.url && Links.isWeb(url)) {
                    put("url", url)
                    put("title", titleAt(tab, url))
                    // The computer finds the new one itself. The one the user chose stays.
                    val stays = ZenWire.flag(was.data.opt("hasStaticIcon")) == true || Links.sameHost(url, was.url)
                    if (!stays) put("icon", "")
                }
                if (tab.label.orEmpty() != was.staticLabel.orEmpty()) put("staticLabel", tab.label)
            }
        if (fields.isEmpty()) return null
        val record = JSONObject(now.cleartexts.getValue(tab.id).toString())
        record.getJSONObject("data").fill(fields)
        return record
    }

    private fun added(tab: Tab): JSONObject? {
        val id = tab.id
        // Known and gone from the server without a word: that isn't for the phone to put back.
        if (id in known.records || id in now.modified) return null
        // One pinned while it was still empty has no address of its own yet.
        val url = tab.homeUrl?.takeIf(Links::isWeb) ?: tab.url
        val place = here[id]?.let(::fields)
        if (place == null || !Links.isWeb(url) || !hasContainer(tab.container)) return null
        placed += id
        val space = phone.spaceOf(id)
        val data =
            JSONObject()
                .put("tabId", id)
                .put("url", url)
                .put("title", titleAt(tab, url))
                .put("icon", "")
                .put("hasStaticIcon", false)
                // An Essential belongs to no workspace, and Zen doesn't tell its container apart.
                .put("defaultContainer", space == null || tab.container == space.container)
        return ZenWire.cleartext(id, "tab", data.fill(place + mapOf("containerGuid" to tab.container, "staticLabel" to tab.label)))
    }

    /** Zen doesn't take a tab in a container it doesn't know; Firefox's own it makes itself. */
    private fun hasContainer(id: String?): Boolean = id == null || (id !in now.tombstones && (Container.builtIn(id) != null || id in now.modified))

    private fun record(split: Split): JSONObject? {
        if (split.id in kept) return null
        val was = there.splits[split.id]
        // Known and gone from the server: that isn't for the phone to put back.
        if (if (was == null) split.id in known.records || split.id in now.modified else !taken(split.id)) return null
        val place = here[split.tabs.first()] ?: return null
        // Those the computer closed only wait here until they are off the screen.
        val mine = split.tabs.filter { it !in now.tombstones }
        // The computer keeps its own order, and the tabs that this app doesn't show.
        val stay = was?.tabs.orEmpty().filter { it in split.tabs || (it !in phone.tabs && it !in phone.closed) }
        val more = mine - stay.toSet()
        val relaid = was != null && Grid.of(was.gridType) != split.grid
        if (was != null && stay == was.tabs && more.isEmpty() && !relaid) return null
        // Those it closed it takes out itself, but it doesn't want to hear of them.
        val tabs = stay - now.tombstones + more
        val free = held.none { other -> other.id != split.id && other.tabs.any(tabs::contains) }
        if (tabs.size !in 2..MAX_PANES || !free || !mine.all { it in placed || (it in there.tabs && there.places[it] == place) }) return null
        // Together with more tabs the computer wouldn't look at how they are laid out: that goes after them.
        if (was != null) return withTabs(split.id, tabs).apply { if (relaid && more.isEmpty()) getJSONObject("data").put("gridType", split.grid.zen) }
        val where = fields(place)?.minus("essential") ?: return null
        val data = JSONObject().put("splitId", split.id).put("gridType", split.grid.zen).put("tabs", JSONArray(tabs))
        return ZenWire.cleartext(split.id, "split", data.fill(where))
    }

    /** The record of a split there with other [tabs]. */
    private fun withTabs(
        id: String,
        tabs: List<String>,
    ): JSONObject = JSONObject(now.cleartexts.getValue(id).toString()).apply { getJSONObject("data").put("tabs", JSONArray(tabs)) }

    private fun titleAt(
        tab: Tab,
        url: String,
    ): String = tab.title.takeIf { tab.url == url }.orEmpty().ifBlank { url }

    private fun exists(place: Place): Boolean =
        when (place) {
            Place.Essentials -> true
            is Place.Pinned -> phone.space(place.spaceId) != null
            is Place.Open -> phone.space(place.spaceId) != null
            is Place.InFolder -> place.folderId in phone.folders
        }

    /** How a record says it; null when the computer has no such place. */
    private fun fields(place: Place): Map<String, Any?>? {
        if (!there.has(place)) return null
        val space =
            when (place) {
                Place.Essentials -> null
                is Place.Pinned -> place.spaceId
                is Place.Open -> place.spaceId
                is Place.InFolder -> there.workspaceOf(place.folderId)
            }
        return mapOf(
            "essential" to (place == Place.Essentials),
            "pinned" to (place !is Place.Open),
            "workspaceUuid" to space,
            "folderId" to (place as? Place.InFolder)?.folderId,
        )
    }

    private fun JSONObject.fill(fields: Map<String, Any?>): JSONObject = apply { fields.forEach { (name, value) -> put(name, value ?: JSONObject.NULL) } }
}
