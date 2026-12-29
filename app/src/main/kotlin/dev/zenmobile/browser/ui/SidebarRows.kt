package dev.zenmobile.browser.ui

import dev.zenmobile.browser.model.BrowserState
import dev.zenmobile.browser.model.Folder
import dev.zenmobile.browser.model.Place
import dev.zenmobile.browser.model.Position
import dev.zenmobile.browser.model.Space
import dev.zenmobile.browser.model.Split
import dev.zenmobile.browser.model.Tab
import dev.zenmobile.browser.model.splitOf

/** One line of the sidebar. [depth] is how many folders it is in. */
sealed interface SidebarRow {
    val id: String
    val depth: Int

    /** The same as long as it is the same line for the user. */
    val key: String get() = id

    data class TabRow(
        val tab: Tab,
        override val depth: Int,
    ) : SidebarRow {
        override val id get() = tab.id
    }

    data class SplitRow(
        val split: Split,
        val tabs: List<Tab>,
        override val depth: Int,
    ) : SidebarRow {
        override val id get() = split.id

        // A split gets a new id when it is moved.
        override val key get() = split.tabs.first()
    }

    data class FolderRow(
        val folder: Folder,
        override val depth: Int,
    ) : SidebarRow {
        override val id get() = folder.id
    }
}

/** The pinned lines of a workspace. Whatever is collapsed still shows the tab on screen, as in Zen. */
fun BrowserState.pinnedRows(space: Space): List<SidebarRow> = rows(space.pinned, 0, space.pinnedCollapsed, space.selected)

fun BrowserState.openRows(space: Space): List<SidebarRow> = tabRows(space.tabs, 0)

/** The Essentials a workspace shows; a split is one tile. */
fun BrowserState.essentialRows(space: Space): List<SidebarRow> = tabRows(essentialsOf(space), 0)

/** Lines for tabs; those of a split share one. */
private fun BrowserState.tabRows(
    ids: List<String>,
    depth: Int,
): List<SidebarRow> =
    ids
        .mapNotNull { id ->
            val split = splitOf(id)
            if (split == null) tabs[id]?.let { SidebarRow.TabRow(it, depth) } else SidebarRow.SplitRow(split, split.tabs.mapNotNull(tabs::get), depth)
        }.distinctBy { it.id }

private fun BrowserState.rows(
    ids: List<String>,
    depth: Int,
    collapsed: Boolean,
    selected: String?,
): List<SidebarRow> {
    if (collapsed) {
        val shown = selected?.takeIf { it in ids || ids.any { id -> it in tabsInside(id) } }
        return tabRows(listOfNotNull(shown), depth)
    }
    return ids
        .flatMap { id ->
            val folder = folders[id]
            if (folder == null) {
                tabRows(listOf(id), depth)
            } else {
                listOf(SidebarRow.FolderRow(folder, depth)) + rows(folder.children, depth + 1, folder.collapsed, selected)
            }
        }.distinctBy { it.id }
}

/** Which line of the list shows a tab: the name comes first, and there are [between] more after the pinned ones. */
internal fun lineShowing(
    tabId: String?,
    pinned: List<SidebarRow>,
    open: List<SidebarRow>,
    between: Int,
): Int? {
    fun List<SidebarRow>.place() = indexOfFirst { row -> if (row is SidebarRow.SplitRow) row.tabs.any { it.id == tabId } else row.id == tabId }.takeIf { it >= 0 }
    return pinned.place()?.let { 1 + it } ?: open.place()?.let { 1 + pinned.size + between + it }
}

/** The folders of a workspace from the outside in, collapsed or not. */
fun BrowserState.foldersOf(space: Space): List<Folder> {
    fun inside(ids: List<String>): List<Folder> = ids.mapNotNull(folders::get).flatMap { listOf(it) + inside(it.children) }
    return inside(space.pinned)
}

/** What a line stands for in its list: the tabs of a split, else only itself. */
fun BrowserState.itemsOf(id: String): List<String> = splits[id]?.tabs ?: listOf(id)

/** What a dragged item can be held over. */
sealed interface DropZone {
    /** A tab, a folder, a split or an Essential. */
    data class Item(val id: String) : DropZone

    data object Essentials : DropZone

    /** The workspace's name: the start of its pinned items. */
    data class PinnedStart(val spaceId: String) : DropZone

    /** The line between pinned and open tabs. */
    data class PinnedEnd(val spaceId: String) : DropZone

    /** The "new tab" button: the start of open tabs. */
    data class OpenStart(val spaceId: String) : DropZone

    /** The empty rest of the list. */
    data class OpenEnd(val spaceId: String) : DropZone

    /** A workspace's icon at the bottom. */
    data class SpaceIcon(val spaceId: String) : DropZone
}

enum class DropEdge { BEFORE, INSIDE, AFTER }

/** Where a tab, a folder or a split lands when let go there; the index doesn't count what is moved, as `move` expects. */
fun BrowserState.dropPosition(
    id: String,
    zone: DropZone,
    edge: DropEdge,
): Position? {
    val moved = itemsOf(id)
    val from = positionOf(moved.first()) ?: return null
    val (place, index) =
        when (zone) {
            DropZone.Essentials -> Position(Place.Essentials, essentials.size)
            is DropZone.PinnedStart -> Position(Place.Pinned(zone.spaceId), 0)
            is DropZone.PinnedEnd -> Position(Place.Pinned(zone.spaceId), items(Place.Pinned(zone.spaceId)).size)
            is DropZone.OpenStart -> Position(Place.Open(zone.spaceId), 0)
            is DropZone.OpenEnd -> Position(Place.Open(zone.spaceId), items(Place.Open(zone.spaceId)).size)
            is DropZone.SpaceIcon -> {
                if (spaceOf(moved.first())?.id == zone.spaceId) return null
                if (from.place is Place.Open) Position(Place.Open(zone.spaceId), 0) else Position(Place.Pinned(zone.spaceId), Int.MAX_VALUE)
            }
            is DropZone.Item -> {
                if (zone.id == id) return null
                val folder = folders[zone.id]
                val there = itemsOf(zone.id)
                val at = positionOf(there.first()) ?: return null
                when {
                    folder != null && edge == DropEdge.INSIDE -> Position(Place.InFolder(folder.id), folder.children.size)
                    folder != null && edge == DropEdge.AFTER && !folder.collapsed -> Position(Place.InFolder(folder.id), 0)
                    edge == DropEdge.AFTER -> Position(at.place, at.index + there.size)
                    else -> at
                }
            }
        }
    return Position(place, index - items(place).take(index).count { it in moved })
}
