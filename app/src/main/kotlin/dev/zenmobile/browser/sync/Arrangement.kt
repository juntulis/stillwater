package dev.zenmobile.browser.sync

import dev.zenmobile.browser.model.BrowserState
import dev.zenmobile.browser.model.Place
import dev.zenmobile.sync.ZenFolder
import dev.zenmobile.sync.ZenLayout
import dev.zenmobile.sync.ZenRecord
import dev.zenmobile.sync.ZenSpace
import dev.zenmobile.sync.ZenSplit
import dev.zenmobile.sync.ZenTab

/** Where the phone has its tabs and folders. */
internal fun BrowserState.arrangement(): Map<String, Place> {
    val all = mutableMapOf<String, Place>()
    essentials.forEach { all[it] = Place.Essentials }
    spaces.forEach { space ->
        space.pinned.forEach { all[it] = Place.Pinned(space.id) }
        space.tabs.forEach { all[it] = Place.Open(space.id) }
    }
    folders.values.forEach { folder -> folder.children.forEach { all[it] = Place.InFolder(folder.id) } }
    return all
}

/** Where Zen has its tabs and folders. Tabs of a split are listed one by one in its place. */
internal class ZenArrangement(records: List<ZenRecord>) {
    val spaces = records.filterIsInstance<ZenSpace>().associateBy { it.id }
    val folders = records.filterIsInstance<ZenFolder>().associateBy { it.id }
    val tabs = records.filterIsInstance<ZenTab>().filter { it.url != "about:blank" }.associateBy { it.id }
    val splits = records.filterIsInstance<ZenSplit>().associateBy { it.id }
    private val layout = records.filterIsInstance<ZenLayout>().firstOrNull()

    /** Workspace ids. */
    val order: List<String> = (layout?.spaces.orEmpty().filter { it in spaces } + spaces.keys).distinct()

    val places: Map<String, Place> =
        buildMap {
            folders.values.forEach { folder ->
                val parent = folder.parentFolderId?.takeIf { it in folders }
                (parent?.let(Place::InFolder) ?: workspaceOf(folder.id)?.let(Place::Pinned))?.let { put(folder.id, it) }
            }
            tabs.values.forEach { tab ->
                val parent = tab.folderId?.takeIf { it in folders }
                val space = workspaceOf(tab.id)
                val place =
                    when {
                        tab.isEssential -> Place.Essentials
                        parent != null -> Place.InFolder(parent)
                        space == null -> null
                        tab.isNormalTab -> Place.Open(space)
                        else -> Place.Pinned(space)
                    }
                if (place != null) put(tab.id, place)
            }
        }

    private val members = places.entries.groupBy({ it.value }, { it.key })

    fun items(place: Place): List<String> {
        val named =
            when (place) {
                // Zen lists them by container; here each tab knows its own.
                Place.Essentials -> layout?.essentials.orEmpty().let { all -> all["default"].orEmpty() + all.minus("default").values.flatten() }
                is Place.Pinned -> spaces[place.spaceId]?.children.orEmpty()
                is Place.Open -> spaces[place.spaceId]?.children.orEmpty()
                is Place.InFolder -> folders[place.folderId]?.children.orEmpty()
            }
        return (named.flatMap { splits[it]?.tabs ?: listOf(it) }.filter { places[it] == place } + members[place].orEmpty()).distinct()
    }

    /** Whether Zen has such a place. */
    fun has(place: Place): Boolean =
        when (place) {
            Place.Essentials -> true
            is Place.Pinned -> place.spaceId in spaces
            is Place.Open -> place.spaceId in spaces
            is Place.InFolder -> place.folderId in folders && workspaceOf(place.folderId) in spaces
        }

    fun workspaceOf(id: String): String? =
        tabs[id]?.workspaceUuid
            ?: folders[id]?.workspaceUuid
            ?: spaces.values.firstOrNull { id in it.children }?.id
            ?: order.firstOrNull()
}
