package dev.zenmobile.browser.sync

import dev.zenmobile.browser.model.BrowserState
import dev.zenmobile.browser.model.Container
import dev.zenmobile.browser.model.Folder
import dev.zenmobile.browser.model.Grid
import dev.zenmobile.browser.model.MAX_PANES
import dev.zenmobile.browser.model.Place
import dev.zenmobile.browser.model.Space
import dev.zenmobile.browser.model.Split
import dev.zenmobile.browser.model.Tab
import dev.zenmobile.browser.model.canShow
import dev.zenmobile.browser.model.containersInUse
import dev.zenmobile.browser.model.onScreen
import dev.zenmobile.browser.model.selectTab
import dev.zenmobile.browser.model.splitOf
import dev.zenmobile.browser.model.tidied
import dev.zenmobile.browser.pages.IconMessage
import dev.zenmobile.browser.theme.SpaceTheme
import dev.zenmobile.sync.Canonical
import dev.zenmobile.sync.ZenFolder
import dev.zenmobile.sync.ZenRecord
import dev.zenmobile.sync.ZenSnapshot
import dev.zenmobile.sync.ZenSplit
import dev.zenmobile.sync.ZenTab
import dev.zenmobile.sync.ZenWire

/** What the phone holds after taking over the computer's changes. */
class Taken(
    val state: BrowserState,
    /** The next `before`. */
    val known: Known,
    /** Containers this account had and has deleted, that nothing here is in any more: what sites kept in them isn't wanted either. */
    val dropped: Set<String> = emptySet(),
)

/**
 * Brings the computer's changes since [before] into the phone's state. What only the phone changed
 * stays as it is here; where both sides changed the same thing, the computer's change is taken.
 *
 * - Something disappears here only when the computer says it was deleted. A record that is merely
 *   missing deletes nothing.
 * - What was closed here stays closed until the computer changes it.
 * - Containers are the computer's alone: the phone never changes them. One that was deleted there stays
 *   while something here is still in it.
 * - The pages on screen, and those [busy] (playing something), are never closed, sent elsewhere or put
 *   into another container: they follow the computer when they are free again, unless the user goes on
 *   in them.
 * - Which tabs are shown side by side is common; how big they are and in what order is each side's own.
 * - Zen doesn't take a page it has open elsewhere: it answers with the address it is at. Then each
 *   side stays where it is.
 */
fun BrowserState.take(
    before: Known,
    now: ZenSnapshot,
    busy: (String) -> Boolean = { false },
): Taken {
    val shown = onScreen.toSet()
    return Merge(this, before.arrived(now), now) { it in shown || busy(it) }.run()
}

/**
 * The phone's state as if it had never had anything but what the computer has [now]. A container it
 * doesn't have is only out of sight: another account may know it, so what sites kept in it stays.
 */
fun BrowserState.replacedBy(now: ZenSnapshot): Taken {
    val taken = BrowserState.initial().copy(recent = recent, separateEssentials = separateEssentials, containers = containers).take(Known(), now)
    // What can't be read now isn't gone, and Zen uses Firefox's own without there being a record.
    val used = taken.state.containersInUse
    val state = taken.state.run { copy(containers = containers.filterKeys { it in now.cleartexts || it in now.unreadable || it in used }) }
    val spaces =
        state.spaces.map { space ->
            val mine = space(space.id) ?: return@map space
            space.copy(selected = mine.selected?.takeIf { state.canShow(space, it) }, pinnedCollapsed = mine.pinnedCollapsed)
        }
    // The computer knows nothing about this.
    val shown = state.tabs.mapValues { (id, tab) -> tab.copy(desktop = tabs[id]?.desktop == true) }
    return Taken(state.copy(spaces = spaces, tabs = shown, currentSpaceId = currentSpaceId.takeIf { state.space(it) != null } ?: state.currentSpaceId), taken.known)
}

private class Merge(
    private val phone: BrowserState,
    private val before: Known,
    private val now: ZenSnapshot,
    private val busy: (String) -> Boolean,
) {
    private val old = ZenArrangement(before.records.values.mapNotNull(ZenWire::decode))
    private val new = ZenArrangement(now.records)
    private val here = phone.arrangement()

    /** What the computer put into its splits since the phone last looked, by split. */
    private val put: Map<String, Set<String>> =
        new.splits.mapValues { (id, split) -> split.tabs.toSet() - old.splits[id]?.tabs.orEmpty().toSet() }.filterValues { it.isNotEmpty() }

    /** Those tabs, and the others that are in those splits: there, as long as the user hasn't taken them out here. */
    private val joined: Set<String> =
        put.flatMapTo(mutableSetOf()) { (id, come) ->
            val mine = phone.splits[id]?.tabs
            new.splits.getValue(id).tabs.filter { mine == null || it in mine || it in come }
        }

    private val containers = containers()
    private val spaces = spaces()
    private val folders = folders()
    private val tabs = tabs()
    private val places = places()

    fun run(): Taken {
        val members = places.entries.groupBy({ it.value }, { it.key })

        fun items(place: Place): List<String> =
            merged(phone.items(place), new.items(place), old.items(place), members[place].orEmpty().toSet())

        val filled = spaces.mapValues { (id, space) -> space.copy(pinned = items(Place.Pinned(id)), tabs = items(Place.Open(id))) }
        val state =
            phone.copy(
                spaces = kept(filled).map(filled::getValue),
                essentials = items(Place.Essentials),
                tabs = tabs.filterKeys { it in places }.mapValues { (id, tab) -> tab.placed(places.getValue(id)) },
                folders = folders.filterKeys { it in places }.mapValues { (id, folder) -> folder.copy(children = items(Place.InFolder(id))) },
                splits = splits(),
            ).tidied()
        // Only what the computer may still have; a record that is merely missing may come back.
        val gone = (phone.closed + phone.hidden).filter { it in now.cleartexts || it in before.records } - now.tombstones - state.ids
        // Closed as it is there now, not as it was: else it isn't the phone's to delete.
        val closed = gone.filterTo(mutableSetOf()) { it in phone.closed && same(it) }
        val used = state.containersInUse
        val dropped = before.containers.filterTo(mutableSetOf()) { it in now.tombstones && it !in used }
        return Taken(
            selected(state).copy(closed = closed, hidden = gone.toSet() - closed, containers = phone.containers.filterKeys { it !in now.tombstones || it in used } + containers),
            known(state.ids + gone).copy(containers = before.containers + containers.keys - dropped),
            dropped,
        )
    }

    // What there is

    private fun containers(): Map<String, Container> =
        now.cleartexts.filterValues { it.opt("kind") == "container" }.mapValues { (id, record) ->
            val data = record.getJSONObject("data")

            fun text(name: String) = (data.opt(name) as? String).orEmpty()
            Container(id, text("name"), text("icon"), text("color"))
        }

    private fun spaces(): Map<String, Space> {
        val all = phone.spaces.associateByTo(linkedMapOf()) { it.id }
        new.spaces.values.forEach { space ->
            val mine = all[space.id]
            val was = old.spaces[space.id]
            if (mine != null) {
                all[space.id] =
                    mine.copy(
                        name = newer(was, space, mine.name) { it.name.orEmpty() },
                        icon = newer(was, space, mine.icon) { it.icon },
                        theme = newer(was, space, mine.theme) { SpaceTheme.fromJson(it.data.optJSONObject("theme")) },
                        container = space.containerGuid,
                    )
            } else if (arrives(space.id)) {
                all[space.id] =
                    Space(
                        id = space.id,
                        name = space.name.orEmpty(),
                        icon = space.icon,
                        theme = SpaceTheme.fromJson(space.data.optJSONObject("theme")),
                        container = space.containerGuid,
                    )
            }
        }
        return all
    }

    private fun folders(): Map<String, Folder> {
        val all = phone.folders.toMutableMap()
        new.folders.values.forEach { folder ->
            val mine = all[folder.id]
            val was = old.folders[folder.id]
            if (mine != null) {
                all[folder.id] =
                    mine.copy(
                        name = newer(was, folder, mine.name) { it.name.orEmpty() },
                        icon = newer(was, folder, mine.icon) { it.icon },
                    )
            } else if (arrives(folder.id)) {
                all[folder.id] = Folder(folder.id, folder.name.orEmpty(), folder.icon, collapsed = true)
            }
        }
        return all - deleted(old.folders)
    }

    private fun tabs(): Map<String, Tab> {
        val all = phone.tabs.toMutableMap()
        new.tabs.values.forEach { tab ->
            val mine = all[tab.id]
            if (mine != null) {
                all[tab.id] = changed(mine, old.tabs[tab.id], tab)
            } else if (arrives(tab.id)) {
                all[tab.id] = Tab(tab.id, tab.url, tab.title.orEmpty(), iconOf(tab), tab.staticLabel, container = tab.containerGuid)
            }
        }
        return all - deleted(old.tabs).filterNot(busy).toSet()
    }

    /** Those the computer made or changed come first: a tab that both sides put into different splits goes into its one. */
    private fun splits(): Map<String, Split> {
        val changed = linkedMapOf<String, Split>()
        val gone = deleted(old.splits).toMutableSet()
        new.splits.values.forEach { split ->
            val mine = phone.splits[split.id]
            if (mine == null && !arrives(split.id) && !returns(split)) return@forEach
            val theirs = if (mine == null) added(split) else changed(mine, old.splits[split.id], split)
            if (theirs == null) gone += split.id else if (theirs != mine) changed[split.id] = theirs
        }
        return changed + phone.splits.filter { (id, split) -> id !in changed && (id !in gone || split.tabs.any(::isLate)) }
    }

    /** Whether it was given up here only because of a tab closed here, which the computer has brought back. */
    private fun returns(split: ZenSplit): Boolean = split.tabs.any { it in tabs && it !in phone.tabs } && split.tabs.none { phone.splitOf(it) != null }

    private fun added(split: ZenSplit): Split? =
        split.tabs.distinct().filter(tabs::containsKey).take(MAX_PANES).takeIf { it.size > 1 }?.let { Split.of(split.id, it, Grid.of(split.gridType)) }

    /** The phone's split with what the computer changed in its; null when that leaves none. */
    private fun changed(
        mine: Split,
        was: ZenSplit?,
        now: ZenSplit,
    ): Split? {
        val theirs = now.tabs.distinct().filter(tabs::containsKey)
        val were = was?.tabs?.distinct()?.filter(phone.tabs::containsKey) ?: mine.tabs
        val come = theirs - were.toSet() - mine.tabs.toSet()
        // When there isn't room for all, the computer's come first, and then those still on screen.
        val room = (MAX_PANES - come.size - mine.tabs.count(theirs::contains)).coerceAtLeast(0)
        val own = mine.tabs.filter { it !in theirs && (it !in were || isLate(it)) }.sortedByDescending(::isLate).take(room)
        val left = mine.tabs.filter { it in theirs || it in own }
        val all = (left + come).take(MAX_PANES)
        if (all.size < 2) return null
        val grid = Grid.of(now.gridType)
        val reordered = were.filter { it in theirs } != theirs.filter { it in were }
        val order = if (reordered) all.sortedBy { id -> theirs.indexOf(id).let { if (it < 0) theirs.size else it } } else all
        if (reordered || grid != (if (was == null) mine.grid else Grid.of(was.gridType)) || left.size < 2) return Split.of(mine.id, order, grid)
        return (all - left.toSet()).fold(mine.keeping { it in left } ?: return null) { split, tab -> split.adding(tab) }
    }

    /** A page the computer closed, but that is still in use here, stays where it is until then. */
    private fun isLate(tabId: String): Boolean = tabId in now.tombstones && tabId in tabs

    /** Whether something the phone doesn't have should appear: not if the user closed it here and it is still the same. */
    private fun arrives(id: String): Boolean {
        if (id !in phone.closed && id !in phone.hidden) return true
        // Without a record the app was stopped before it could remember it.
        return id in before.records && !same(id)
    }

    /** Whether the computer, as far as is known, hasn't changed it since the phone last looked, nor put it beside another tab. */
    private fun same(id: String): Boolean {
        val was = before.records[id]
        if (was == null || put.values.any { id in it }) return false
        val there = now.cleartexts[id] ?: return true
        return Canonical.digest(was) == Canonical.digest(there)
    }

    /** Only what came from the computer: an id it never had here isn't its to delete. */
    private fun deleted(known: Map<String, ZenRecord>): Set<String> = now.tombstones.filterTo(mutableSetOf()) { it in known }

    /** A value both sides may change: the computer's if it is new or changed there, else the phone's. */
    private fun <R : ZenRecord, T> newer(
        was: R?,
        now: R,
        mine: T,
        value: (R) -> T,
    ): T = value(now).let { if (was == null || value(was) != it) it else mine }

    private fun changed(
        mine: Tab,
        was: ZenTab?,
        now: ZenTab,
    ): Tab {
        val container = if (busy(mine.id)) mine.container else now.containerGuid
        val labelled = mine.copy(label = newer(was, now, mine.label) { it.staticLabel }, container = container)
        val went = was == null || went(mine, now)
        if (now.isEssential || !now.isNormalTab) {
            val home = labelled.copy(homeUrl = if (was?.url != now.url) now.url else mine.homeUrl ?: now.url)
            // One that wandered off from its own address stays there, as in Zen.
            val atHome = mine.url == mine.homeUrl || mine.url == leaving(mine)
            return if (went && atHome && !busy(mine.id)) home.shows(now) else home.described(was, now)
        }
        if (went && !busy(mine.id)) return labelled.shows(now)
        // Once the computer has gone elsewhere, only what the user does from now on counts here.
        return labelled.copy(unsent = labelled.unsent.takeIf { !went && it != now.url && labelled.url != now.url }).described(was, now)
    }

    /** Whether the computer has taken a tab elsewhere, and the phone hasn't followed yet. */
    private fun went(
        tab: Tab,
        now: ZenTab,
    ): Boolean = leaving(tab) != now.url && now.url !in before.over[tab.id].orEmpty()

    /** The computer's address of a tab as far as the phone followed it. The user going on here is as good as following. */
    private fun leaving(tab: Tab): String = before.late[tab.id].takeIf { tab.unsent == null } ?: old.tabs[tab.id]?.url ?: tab.url

    private fun Tab.shows(record: ZenTab): Tab = copy(url = record.url, title = record.title.orEmpty(), iconUrl = iconOf(record), unsent = null)

    /** The title and the icon, if the tab is at the same page and they changed on the computer. */
    private fun Tab.described(
        was: ZenTab?,
        now: ZenTab,
    ): Tab {
        if (url != now.url || busy(id)) return this
        return copy(
            title = if (was?.title != now.title) now.title?.ifBlank { null } ?: title else title,
            iconUrl = if (was?.icon != now.icon) iconOf(now) ?: iconUrl else iconUrl,
        )
    }

    // Where it is

    private fun places(): Map<String, Place> {
        val all = mutableMapOf<String, Place>()
        (folders.keys + tabs.keys).forEach { id -> placeOf(id)?.let { all[id] = it } }
        // Without a place for a folder there is none for what is in it.
        while (true) {
            val lost = all.filterValues { it is Place.InFolder && it.folderId !in all }.keys.toList()
            if (lost.isEmpty()) break
            lost.forEach { id -> if (id in here) all[id] = Place.Pinned(spaceOf(id)) else all.remove(id) }
        }
        // Each side may have put one folder into the other.
        folders.keys.forEach { id -> if (id in all && loops(id, all)) all[id] = Place.Pinned(spaceOf(id)) }
        return all
    }

    /** Null for what has no place here: its workspace was deleted on the phone. */
    private fun placeOf(id: String): Place? {
        val mine = here[id]
        val theirs = new.places[id]
        // A split can be in one place only, and the computer's is where its tabs are there.
        val moved = theirs != null && (mine == null || theirs != old.places[id] || id in joined)
        var place = if (moved) theirs else mine
        // Its folder is gone: the tab stays where the folder was.
        val passed = mutableSetOf<String>()
        while (place is Place.InFolder && place.folderId !in folders) {
            place = if (passed.add(place.folderId)) here[place.folderId] ?: new.workspaceOf(id)?.let(Place::Pinned) else null
        }
        return place?.takeIf(::exists) ?: mine?.takeIf(::exists) ?: mine?.let { Place.Pinned(spaceOf(id)) }
    }

    private fun exists(place: Place): Boolean =
        when (place) {
            Place.Essentials -> true
            is Place.Pinned -> place.spaceId in spaces
            is Place.Open -> place.spaceId in spaces
            is Place.InFolder -> place.folderId in folders
        }

    /** Whether a folder is inside itself, or deeper than anybody puts one. */
    private fun loops(
        id: String,
        places: Map<String, Place>,
    ): Boolean {
        val passed = mutableSetOf(id)
        var place = places[id]
        while (place is Place.InFolder) {
            if (!passed.add(place.folderId) || passed.size > MAX_DEPTH) return true
            place = places[place.folderId]
        }
        return false
    }

    /** Some workspace that exists here, the item's own if possible. */
    private fun spaceOf(id: String): String =
        listOfNotNull(new.workspaceOf(id), phone.spaceOf(id)?.id).firstOrNull { it in spaces } ?: phone.currentSpaceId

    /** The address to return to exists only while the tab is pinned. */
    private fun Tab.placed(place: Place): Tab = copy(homeUrl = if (place is Place.Open) null else homeUrl ?: url)

    // In what order

    /** The workspaces that stay, in order. One with something in it stays even if the computer deleted it. */
    private fun kept(filled: Map<String, Space>): List<String> {
        val deleted = deleted(old.spaces)
        val gone =
            filled.values.filter { space ->
                val empty = space.pinned.isEmpty() && space.tabs.isEmpty()
                empty && (space.id in deleted || isStarter(space))
            }
        val order = merged(phone.spaces.map { it.id }, new.order, old.order, filled.keys)
        return (order - gone.map { it.id }.toSet()).ifEmpty { order.take(1) }
    }

    /** The empty workspace every phone starts with isn't needed once the computer's come for the first time. */
    private fun isStarter(space: Space): Boolean =
        before.records.isEmpty() && new.spaces.isNotEmpty() && space.id !in new.spaces && phone.spaces.size == 1 &&
            space.name in BrowserState.STARTER_NAMES && space.copy(name = "") == BrowserState.initial().spaces.first().copy(id = space.id, name = "")

    /**
     * One order out of two. The phone's holds until the computer changes its own; what only the other
     * side has goes after the item it follows there.
     */
    private fun merged(
        mine: List<String>,
        theirs: List<String>,
        were: List<String>,
        members: Set<String>,
    ): List<String> {
        val phones = mine.filter { it in members }
        val computers = theirs.filter { it in members }
        val common = were.toSet() intersect computers.toSet()
        val reordered = were.filter { it in common } != computers.filter { it in common }
        return (if (reordered) weave(computers, phones) else weave(phones, computers)).let { it + (members - it.toSet()) }
    }

    private fun weave(
        main: List<String>,
        other: List<String>,
    ): List<String> {
        val result = main.toMutableList()
        val present = main.toMutableSet()
        other.forEachIndexed { index, id ->
            if (present.add(id)) result.add(if (index == 0) 0 else result.indexOf(other[index - 1]) + 1, id)
        }
        return result
    }

    // The rest

    /** The page on screen stays there, even if the computer moved its tab to another workspace. */
    private fun selected(state: BrowserState): BrowserState {
        val valid = state.copy(currentSpaceId = state.currentSpaceId.takeIf { state.space(it) != null } ?: state.spaces.first().id)
        val shown = phone.selectedTab?.id
        return valid
            .copy(spaces = valid.spaces.map { space -> if (space.selected?.let { valid.canShow(space, it) } == false) space.copy(selected = null) else space })
            .let { if (shown != null) it.selectTab(shown) else it }
    }

    /**
     * What the server has now, and what it had about [ids] it doesn't list: a missing record may come
     * back, and what was deleted there but is still in use here is deleted later.
     */
    private fun known(ids: Set<String>): Known {
        val late = mutableMapOf<String, String>()
        phone.tabs.values.forEach { tab ->
            val there = new.tabs[tab.id]
            val left = if (there == null) before.late[tab.id] else leaving(tab).takeIf { busy(tab.id) && went(tab, there) }
            if (left != null) late[tab.id] = left
        }
        // Whatever the computer said about the address since then, it was the answer.
        val over = before.over.filterKeys { id -> id in ids && (new.tabs[id] == null || new.tabs[id]?.url == old.tabs[id]?.url) }
        return Known(before.records.filterKeys(ids::contains) + now.cleartexts, late, over)
    }

    /** Only pictures the record itself holds: the other addresses mean something only on the computer. */
    private fun iconOf(tab: ZenTab): String? = tab.icon?.takeIf { it.startsWith("data:image/") }?.let(IconMessage::key)

    private companion object {
        /** Zen itself allows 5. */
        const val MAX_DEPTH = 20
    }
}
