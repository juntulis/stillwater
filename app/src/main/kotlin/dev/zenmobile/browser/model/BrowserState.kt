package dev.zenmobile.browser.model

import dev.zenmobile.browser.pages.Links
import dev.zenmobile.browser.theme.SpaceTheme
import dev.zenmobile.browser.tr
import java.util.UUID

/** Zen's own limit (`zen.tabs.essentials.max`). */
const val MAX_ESSENTIALS = 12

/**
 * An open page. Where it sits (Essentials, pinned, a folder, open tabs) is known only by the list
 * that holds its id, so a tab can never be in two places. Field names in Zen's `tab` record:
 * [iconUrl] = `icon`, [label] = `staticLabel`.
 */
data class Tab(
    val id: String,
    val url: String,
    val title: String = "",
    val iconUrl: String? = null,
    /** The name the user gave it; the page can't change it. */
    val label: String? = null,
    /** The address a pinned tab or an Essential returns to; null for an ordinary tab. */
    val homeUrl: String? = null,
    /** Zen's `containerGuid`; null is no container. */
    val container: String? = null,
    /**
     * The address the user went to here, while the computer doesn't know that. The page may have gone
     * on from there by itself, for example to a sign-in page. Counts only for an ordinary tab.
     */
    val unsent: String? = null,
    /** Sites are asked for what they give to a computer. Known only to this phone. */
    val desktop: Boolean = false,
) {
    val name: String get() = label ?: title.ifBlank { withoutLogin(url).removePrefix("https://").removePrefix("http://").removeSuffix("/") }

    /**
     * The page is at [url] now, maybe [byUser]. Without a [title] the old one stays only at the old
     * address; the icon stays within a site.
     */
    fun at(
        url: String,
        title: String?,
        byUser: Boolean = false,
    ): Tab =
        copy(
            url = url,
            title = title ?: if (url == this.url) this.title else "",
            iconUrl = iconUrl.takeIf { url == this.url || Links.sameHost(url, this.url) },
            unsent = if (byUser && url != this.url) url else unsent,
        )
}

data class Folder(
    val id: String,
    val name: String,
    val icon: String? = null,
    /** Tab and folder ids, in order. */
    val children: List<String> = emptyList(),
    val collapsed: Boolean = false,
)

/** A workspace. Zen's `children` is [pinned] followed by [tabs]. */
data class Space(
    val id: String,
    val name: String,
    /** An emoji, or `chrome://browser/skin/zen-icons/selectable/<name>.svg`, as Zen stores it. */
    val icon: String? = null,
    val theme: SpaceTheme = SpaceTheme(),
    /** Pinned tab and folder ids, in order. */
    val pinned: List<String> = emptyList(),
    /** Ordinary open tab ids, in order. */
    val tabs: List<String> = emptyList(),
    /** The tab this workspace shows; null shows the empty workspace. May be an Essential. */
    val selected: String? = null,
    val pinnedCollapsed: Boolean = false,
    /** Zen's `containerGuid`: new tabs get it, and it decides which Essentials are shown. Null is no container. */
    val container: String? = null,
)

/** A list that holds tabs. */
sealed interface Place {
    data object Essentials : Place

    data class Pinned(val spaceId: String) : Place

    data class Open(val spaceId: String) : Place

    data class InFolder(val folderId: String) : Place
}

data class Position(val place: Place, val index: Int)

/** Everything the sidebar shows. Immutable: every change below returns a new state. */
data class BrowserState(
    /** Never empty. */
    val spaces: List<Space>,
    val currentSpaceId: String,
    /** Of all workspaces; each shows only its [essentialsOf]. */
    val essentials: List<String> = emptyList(),
    val tabs: Map<String, Tab> = emptyMap(),
    val folders: Map<String, Folder> = emptyMap(),
    /** Tabs shown side by side. They stand together in one list, in the split's order; see [tidied]. */
    val splits: Map<String, Split> = emptyMap(),
    /** Tabs, folders, splits and workspaces the user removed here that Zen on the computer may still have. */
    val closed: Set<String> = emptySet(),
    /** Ids of what is gone from here but stays on the computer: what went along with its workspace. */
    val hidden: Set<String> = emptySet(),
    /** Tabs in the order the user was in them, the last one first. Some may be gone. */
    val recent: List<String> = emptyList(),
    /** Whether each container has Essentials of its own (`zen.workspaces.separate-essentials`); else every workspace shows them all. */
    val separateEssentials: Boolean = true,
    /** Those the computer told about, by id. */
    val containers: Map<String, Container> = emptyMap(),
) {
    /** Of everything there is: tabs, folders, splits and workspaces. */
    val ids: Set<String> get() = tabs.keys + folders.keys + splits.keys + spaces.map { it.id }

    val currentSpace: Space get() = spaces.first { it.id == currentSpaceId }
    val selectedTab: Tab? get() = currentSpace.selected?.let(tabs::get)

    fun space(id: String): Space? = spaces.firstOrNull { it.id == id }

    fun items(place: Place): List<String> =
        when (place) {
            Place.Essentials -> essentials
            is Place.Pinned -> space(place.spaceId)?.pinned.orEmpty()
            is Place.Open -> space(place.spaceId)?.tabs.orEmpty()
            is Place.InFolder -> folders[place.folderId]?.children.orEmpty()
        }

    /** Where a tab or a folder sits. */
    fun positionOf(id: String): Position? {
        essentials.indexOf(id).let { if (it >= 0) return Position(Place.Essentials, it) }
        for (space in spaces) {
            space.pinned.indexOf(id).let { if (it >= 0) return Position(Place.Pinned(space.id), it) }
            space.tabs.indexOf(id).let { if (it >= 0) return Position(Place.Open(space.id), it) }
        }
        for (folder in folders.values) {
            folder.children.indexOf(id).let { if (it >= 0) return Position(Place.InFolder(folder.id), it) }
        }
        return null
    }

    /** The workspace a tab or a folder belongs to; null for Essentials, which belong to a container. */
    fun spaceOf(id: String): Space? =
        when (val place = positionOf(id)?.place) {
            null, Place.Essentials -> null
            is Place.Pinned -> space(place.spaceId)
            is Place.Open -> space(place.spaceId)
            is Place.InFolder -> spaceOf(place.folderId)
        }

    /** A folder's tabs, those in inner folders too. */
    fun tabsInside(folderId: String): List<String> =
        folders[folderId]?.children.orEmpty().flatMap { if (it in folders) tabsInside(it) else listOf(it) }

    /** Every tab of a workspace in the order it is shown, Essentials excluded. */
    fun tabsOf(space: Space): List<String> = space.pinned.flatMap { if (it in folders) tabsInside(it) else listOf(it) } + space.tabs

    /**
     * The Essentials a workspace shows, as in Zen: those of its container. One without a container
     * shows those without one, and those whose container no workspace has.
     */
    fun essentialsOf(space: Space): List<String> {
        if (!separateEssentials) return essentials
        val others = if (space.container == null) spaces.mapNotNull { it.container }.toSet() else emptySet()
        return essentials.filter { id ->
            val container = tabs[id]?.container
            container == space.container || (space.container == null && container !in others)
        }
    }

    companion object {
        fun newId(): String = "{${UUID.randomUUID()}}"

        /** What the first space is called, in English and Lithuanian: the phone's language may have changed since. */
        val STARTER_NAMES = listOf("Home", "Namai")

        fun initial(): BrowserState {
            val (english, lithuanian) = STARTER_NAMES
            val space = Space(newId(), tr(english, lithuanian), "🏠")
            return BrowserState(listOf(space), space.id)
        }
    }
}

/** This state, reached by the user from [old]: what is gone is remembered. */
fun BrowserState.remembering(old: BrowserState): BrowserState {
    val gone = old.ids - ids
    return if (old.spaces.any { it.id in gone }) copy(hidden = hidden + gone) else copy(closed = closed + gone)
}

/** Notes that the user is in the tab on screen now. */
fun BrowserState.inUse(): BrowserState {
    val id = currentSpace.selected ?: return this
    return if (recent.firstOrNull() == id) this else copy(recent = (listOf(id) + (recent - id)).take(MAX_RECENT))
}

private const val MAX_RECENT = 50

/** Gives every container Essentials of its own, or all of them to every workspace. A workspace can't stay on one it no longer shows. */
fun BrowserState.keepEssentialsSeparate(separate: Boolean): BrowserState {
    if (separate == separateEssentials) return this
    val changed = copy(separateEssentials = separate)
    return changed.copy(
        spaces = spaces.map { space -> if (space.selected?.let { changed.canShow(space, it) } == false) space.copy(selected = space.tabs.firstOrNull()) else space },
    )
}

/** Returns pinned tabs and Essentials to their own addresses. */
fun BrowserState.sendHome(ids: Collection<String> = tabs.keys): BrowserState =
    ids.fold(this) { state, id -> state.editTab(id) { it.at(it.homeUrl ?: it.url, null) } }

// Selecting

/**
 * Workspaces that show one of these go to the tab used last that is [awake], so that putting several
 * to sleep one after another doesn't wake them again; else to their first open tab.
 */
fun BrowserState.leave(
    ids: Collection<String>,
    awake: (String) -> Boolean,
): BrowserState {
    val others = recent.filter { it !in ids && awake(it) }
    return copy(
        spaces = spaces.map { space -> if (space.selected in ids) space.copy(selected = others.firstOrNull { canShow(space, it) } ?: space.tabs.firstOrNull { it !in ids }) else space },
    )
}

fun BrowserState.selectSpace(id: String): BrowserState = if (space(id) == null) this else copy(currentSpaceId = id)

/** The workspace a tab opens in: its own; for an Essential the current one, or the first that shows it. */
fun BrowserState.opensIn(id: String): Space = spaceOf(id) ?: (listOf(currentSpace) + spaces).firstOrNull { canShow(it, id) } ?: currentSpace

/** Shows a tab in the workspace it [opensIn]; null shows the empty workspace. */
fun BrowserState.selectTab(id: String?): BrowserState {
    if (id != null && id !in tabs) return this
    val space = id?.let(::opensIn) ?: currentSpace
    return editSpace(space.id) { it.copy(selected = id) }.copy(currentSpaceId = space.id)
}

/** Every workspace begins without a tab on screen. */
fun BrowserState.selectNothing(): BrowserState = copy(spaces = spaces.map { it.copy(selected = null) })

// Tabs

/**
 * Adds an ordinary tab: right after [after], or its split, when that is an open tab of the same
 * workspace, else on top. A tab that has no [container] of its own gets the workspace's; for one
 * that is to be without any, say so.
 */
fun BrowserState.openTab(
    tab: Tab,
    spaceId: String = currentSpaceId,
    after: String? = null,
    select: Boolean = true,
    container: String? = tab.container ?: space(spaceId)?.container,
): BrowserState {
    if (space(spaceId) == null || tab.id in tabs) return this
    val opened =
        copy(tabs = tabs + (tab.id to tab.copy(container = container))).editSpace(spaceId) { space ->
            space.copy(tabs = space.tabs.toMutableList().apply { add(indexOf(after) + 1, tab.id) })
        }.tidied()
    return if (select) opened.selectTab(tab.id) else opened
}

fun BrowserState.editTab(
    id: String,
    change: (Tab) -> Tab,
): BrowserState {
    val old = tabs[id] ?: return this
    val new = change(old).copy(id = id)
    return if (new == old) this else copy(tabs = tabs + (id to new))
}

/** Whether a workspace can show a tab: one of its own or of its Essentials. */
fun BrowserState.canShow(
    space: Space,
    tabId: String,
): Boolean = if (tabId in essentials) tabId in essentialsOf(space) else tabId in tabs && spaceOf(tabId)?.id == space.id

/** Whether a tab or a split may join the Essentials on screen: while there is room and, when they are separate, only one of the same container, as in Zen. */
fun BrowserState.fitsEssentials(id: String): Boolean {
    val joining = splits[id]?.tabs ?: listOf(id)
    return joining.all { it in tabs && (!separateEssentials || tabs[it]?.container == currentSpace.container) } &&
        essentialsOf(currentSpace).size + joining.size <= MAX_ESSENTIALS
}

/**
 * Removes a tab for good. Workspaces that were showing it stay with the rest of its split, else move
 * to [next] when they can show it, else to the one [lastUsed] if that is asked for, else to the next
 * open tab, or become empty.
 */
fun BrowserState.closeTab(
    id: String,
    next: String? = null,
    lastUsed: Boolean = false,
): BrowserState {
    if (id !in tabs) return this
    val wanted = splitOf(id)?.tabs.orEmpty() + listOfNotNull(next) + (if (lastUsed) recent else emptyList()) - id
    val selected =
        spaces.associate { space ->
            val shown = if (space.selected != id) space.selected else wanted.firstOrNull { canShow(space, it) } ?: neighbour(space, id)
            space.id to shown
        }
    return detach(id).let { left ->
        left.copy(
            tabs = left.tabs - id,
            spaces = left.spaces.map { it.copy(selected = selected[it.id]) },
        ).tidied()
    }
}

private fun neighbour(
    space: Space,
    id: String,
): String? {
    val index = space.tabs.indexOf(id)
    if (index < 0) return space.tabs.firstOrNull()
    return space.tabs.getOrNull(index + 1) ?: space.tabs.getOrNull(index - 1)
}

/** Closes the ordinary tabs of a workspace; pinned ones stay. */
fun BrowserState.closeOpenTabs(spaceId: String): BrowserState = space(spaceId)?.tabs.orEmpty().fold(this) { state, id -> state.closeTab(id) }

/**
 * Moves a tab, a folder or a whole split; a tab moved by itself leaves its split. [index] counts among
 * the target's items without what is moved, and is clamped; nothing gets inside a split. Returns the state unchanged when the move makes no sense: a folder into itself, among
 * open tabs or Essentials, or a tab into Essentials it doesn't fit.
 */
fun BrowserState.move(
    id: String,
    to: Place,
    index: Int = Int.MAX_VALUE,
): BrowserState {
    val items = splits[id]?.tabs ?: listOf(id)
    val from = positionOf(items.first())?.place ?: return this
    if (id in folders) {
        if (to is Place.Essentials || to is Place.Open) return this
        if (to is Place.InFolder && (to.folderId == id || isInside(to.folderId, id))) return this
    }
    when (to) {
        Place.Essentials -> if (from != to && !fitsEssentials(id)) return this
        is Place.Pinned -> if (space(to.spaceId) == null) return this
        is Place.Open -> if (space(to.spaceId) == null) return this
        is Place.InFolder -> if (to.folderId !in folders) return this
    }
    val moved = if (id in folders) tabsInside(id) else items
    val placed =
        items.fold(leavingSplit(id)) { state, item -> state.detach(item) }.editItems(to) { others ->
            others.toMutableList().apply { addAll(index.coerceIn(0, size), items) }
        }
    // A tab that left a workspace can't stay selected there.
    val shown =
        placed.copy(
            spaces =
                placed.spaces.map { space ->
                    val left = space.selected?.let { it in moved && !placed.canShow(space, it) } == true
                    if (left) space.copy(selected = space.tabs.firstOrNull()) else space
                },
        )
    // The address to return to exists only while the tab is pinned.
    return moved.fold(shown) { state, tab ->
        state.editTab(tab) { it.copy(homeUrl = if (to is Place.Open) null else it.homeUrl ?: it.url) }
    }.tidied()
}

// Folders

fun BrowserState.addFolder(
    folder: Folder,
    spaceId: String = currentSpaceId,
): BrowserState {
    if (space(spaceId) == null || folder.id in folders) return this
    return copy(folders = folders + (folder.id to folder.copy(children = emptyList())))
        .editSpace(spaceId) { it.copy(pinned = it.pinned + folder.id) }
}

fun BrowserState.editFolder(
    id: String,
    change: (Folder) -> Folder,
): BrowserState {
    val old = folders[id] ?: return this
    return copy(folders = folders + (id to change(old).copy(id = id)))
}

/** Removes a folder; its items take its place. */
fun BrowserState.unpackFolder(id: String): BrowserState {
    val children = folders[id]?.children ?: return this
    val at = positionOf(id) ?: return this
    return editItems(at.place) { items -> items.flatMap { if (it == id) children else listOf(it) } }.copy(folders = folders - id)
}

/** Removes a folder with every tab in it. */
fun BrowserState.deleteFolder(id: String): BrowserState {
    val inner = folders[id]?.children ?: return this
    val emptied = inner.fold(this) { state, child -> if (child in state.folders) state.deleteFolder(child) else state.closeTab(child) }
    return emptied.detach(id).let { it.copy(folders = it.folders - id) }
}

// Workspaces

/** Adds a workspace at the end and shows it. */
fun BrowserState.addSpace(space: Space): BrowserState {
    if (space(space.id) != null) return this
    return copy(spaces = spaces + space.copy(pinned = emptyList(), tabs = emptyList(), selected = null), currentSpaceId = space.id)
}

fun BrowserState.editSpace(
    id: String,
    change: (Space) -> Space,
): BrowserState = copy(spaces = spaces.map { if (it.id == id) change(it).copy(id = id) else it })

fun BrowserState.moveSpace(
    id: String,
    index: Int,
): BrowserState {
    val space = space(id) ?: return this
    val others = spaces - space
    return copy(spaces = others.toMutableList().apply { add(index.coerceIn(0, size), space) })
}

/** Removes a workspace with its tabs and folders. The last one can't be removed. */
fun BrowserState.deleteSpace(id: String): BrowserState {
    val space = space(id) ?: return this
    if (spaces.size == 1) return this
    val index = spaces.indexOf(space)
    val folderIds = space.pinned.filter { it in folders }.flatMap { listOf(it) + foldersInside(it) }.toSet()
    val left = spaces - space
    return copy(
        spaces = left,
        currentSpaceId = if (currentSpaceId == id) left[index.coerceAtMost(left.lastIndex)].id else currentSpaceId,
        tabs = tabs - tabsOf(space).toSet(),
        folders = folders - folderIds,
    ).tidied()
}

// Helpers

private fun BrowserState.foldersInside(id: String): List<String> =
    folders[id]?.children.orEmpty().filter { it in folders }.flatMap { listOf(it) + foldersInside(it) }

private fun BrowserState.isInside(
    id: String,
    folderId: String,
): Boolean = id in foldersInside(folderId)

internal fun BrowserState.editItems(
    place: Place,
    change: (List<String>) -> List<String>,
): BrowserState =
    when (place) {
        Place.Essentials -> copy(essentials = change(essentials))
        is Place.Pinned -> editSpace(place.spaceId) { it.copy(pinned = change(it.pinned)) }
        is Place.Open -> editSpace(place.spaceId) { it.copy(tabs = change(it.tabs)) }
        is Place.InFolder -> editFolder(place.folderId) { it.copy(children = change(it.children)) }
    }

/** Takes an item out of the list that holds it. */
private fun BrowserState.detach(id: String): BrowserState = positionOf(id)?.let { at -> editItems(at.place) { it - id } } ?: this
