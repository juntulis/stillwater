package dev.zenmobile.browser.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.zenmobile.browser.Browser
import dev.zenmobile.browser.model.BrowserState
import dev.zenmobile.browser.model.Folder
import dev.zenmobile.browser.model.Place
import dev.zenmobile.browser.model.Space
import dev.zenmobile.browser.model.Tab
import dev.zenmobile.browser.model.addFolder
import dev.zenmobile.browser.model.allContainers
import dev.zenmobile.browser.model.canSplit
import dev.zenmobile.browser.model.closeOpenTabs
import dev.zenmobile.browser.model.deleteFolder
import dev.zenmobile.browser.model.editSpace
import dev.zenmobile.browser.model.editTab
import dev.zenmobile.browser.model.fitsEssentials
import dev.zenmobile.browser.model.move
import dev.zenmobile.browser.model.moveSpace
import dev.zenmobile.browser.model.splitOf
import dev.zenmobile.browser.model.takeOut
import dev.zenmobile.browser.model.unpackFolder
import dev.zenmobile.browser.model.unsplit
import dev.zenmobile.browser.pages.Links
import dev.zenmobile.browser.pages.share
import dev.zenmobile.browser.tr

@Composable
internal fun Entry(
    text: String,
    icon: ImageVector? = null,
    leading: (@Composable () -> Unit)? = icon?.let { { Icon(it, null, Modifier.size(20.dp)) } },
    onClick: () -> Unit,
) = DropdownMenuItem(
    text = { Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis) },
    leadingIcon = leading,
    onClick = onClick,
)

private enum class TabPage { MAIN, SPACES, FOLDERS, CONTAINERS }

/** Everything that can be done with a tab. Those of a split move together. [onShown] is called when there is something to see on the page now. */
@Composable
fun TabMenu(
    browser: Browser,
    ui: ScreenUi,
    tab: Tab,
    expanded: Boolean,
    onShown: () -> Unit = {},
    onDismiss: () -> Unit,
) {
    var page by remember(expanded) { mutableStateOf(TabPage.MAIN) }
    val context = LocalContext.current
    val state = browser.state
    val place = state.positionOf(tab.id)?.place
    val split = state.splitOf(tab.id)
    val moved = split?.id ?: tab.id
    val together = split?.tabs?.mapNotNull(state.tabs::get) ?: listOf(tab)
    val selected = state.selectedTab?.id
    val containers = state.allContainers.filter { it.id != tab.container }

    fun act(action: () -> Unit) {
        onDismiss()
        action()
    }
    DropdownMenu(expanded, onDismiss) {
        when (page) {
            TabPage.MAIN -> {
                if (place is Place.Open) {
                    Entry(tr("Pin", "Prisegti"), Icons.Pin) { act { browser.update { move(moved, Place.Pinned((spaceOf(tab.id) ?: currentSpace).id)) } } }
                } else {
                    Entry(tr("Unpin", "Atsegti"), Icons.Pin) { act { browser.update { move(moved, Place.Open((spaceOf(tab.id) ?: currentSpace).id), 0) } } }
                }
                if (place == Place.Essentials) {
                    Entry(tr("Remove from Essentials", "Išimti iš Essentials"), Icons.Star) { act { browser.update { move(moved, Place.Pinned(currentSpaceId)) } } }
                } else if (state.fitsEssentials(moved)) {
                    Entry(tr("Add to Essentials", "Įdėti į Essentials"), Icons.Star) { act { browser.update { move(moved, Place.Essentials) } } }
                }
                Entry(tr("Move to folder", "Į aplanką"), Icons.Folder) { page = TabPage.FOLDERS }
                if (state.spaces.size > 1) Entry(tr("Move to another space", "Perkelti į kitą erdvę"), Icons.Move) { page = TabPage.SPACES }
                Entry(tr("Rename", "Pervadinti"), Icons.Edit) { act { ui.sheet = Sheet.RenameTab(tab.id) } }
                HorizontalDivider()
                when {
                    split != null -> {
                        if (together.size > 2) Entry(tr("Remove from Split View", "Išimti iš Split View"), Icons.Expand) { act { browser.update { takeOut(tab.id) } } }
                        Entry(tr("Unsplit tabs", "Išardyti Split View"), Icons.Unfold) { act { browser.update { unsplit(split.id) } } }
                        HorizontalDivider()
                    }
                    selected == tab.id -> {
                        Entry(tr("Split the screen", "Padalinti ekraną"), Icons.Split) { act { ui.address = AddressMode.Beside(tab.id) } }
                        HorizontalDivider()
                    }
                    selected != null && state.canSplit(tab.id, selected) -> {
                        Entry(tr("Show side by side", "Rodyti šalia"), Icons.Split) {
                            act {
                                browser.split(tab.id)
                                onShown()
                            }
                        }
                        HorizontalDivider()
                    }
                }
                val live = browser.page?.takeIf { it.tabId == tab.id && Links.isWeb(it.address) }
                if (live != null && browser.settings.engine.translate) {
                    Entry(tr("Translate page", "Versti puslapį"), Icons.Language) {
                        act {
                            live.translation.open()
                            onShown()
                        }
                    }
                }
                if (live != null) {
                    Entry(if (tab.desktop) tr("Mobile version", "Mobili versija") else tr("Desktop version", "Kompiuterio versija"), if (tab.desktop) Icons.Phone else Icons.Computer) {
                        act {
                            browser.showDesktop(tab, !tab.desktop)
                            onShown()
                        }
                    }
                }
                live?.isProtected?.let { on -> Entry(if (on) tr("Turn off tracking protection for the site", "Išjungti apsaugą nuo sekimo svetainei") else tr("Turn on tracking protection for the site", "Įjungti apsaugą nuo sekimo svetainei"), Icons.Shield) { act { live.protect(!on) } } }
                Entry(tr("Copy link", "Kopijuoti nuorodą"), Icons.Copy) { act { copyLink(context, tab.url) } }
                Entry(tr("Share", "Bendrinti"), Icons.Share) { act { share(context, tab.url) } }
                Entry(tr("Duplicate", "Dubliuoti"), Icons.Plus) { act { browser.duplicate(tab) } }
                if (containers.isNotEmpty() || tab.container != null) Entry(tr("Open in container", "Atidaryti konteineryje"), Icons.Container) { page = TabPage.CONTAINERS }
                if (tab.homeUrl != null) {
                    HorizontalDivider()
                    if (tab.homeUrl != tab.url) {
                        Entry(tr("Pin this address", "Prisegti šį adresą"), Icons.Home) { act { browser.update { editTab(tab.id) { it.copy(homeUrl = it.url) } } } }
                    }
                    if (together.any { it.homeUrl != it.url || browser.pages.isLive(it.id) }) {
                        Entry(tr("Reset and unload", "Grąžinti ir užmigdyti"), Icons.Sleep) { act { browser.resetPinned(tab.id) } }
                    }
                }
                HorizontalDivider()
                Entry(tr("Close", "Uždaryti"), Icons.Close) { act { browser.close(tab.id) } }
            }
            TabPage.CONTAINERS -> {
                if (tab.container != null) Entry(tr("No container", "Be konteinerio"), Icons.Close) { act { browser.duplicate(tab, null) } }
                containers.forEach { container ->
                    Entry(container.name, leading = { ContainerIcon(container, LocalChrome.current.onPopup) }) { act { browser.duplicate(tab, container.id) } }
                }
            }
            TabPage.SPACES ->
                state.spaces.filter { it.id != (state.spaceOf(tab.id) ?: state.currentSpace).id }.forEach { space ->
                    SpaceEntry(space) {
                        act { browser.update { move(moved, if (place is Place.Open) Place.Open(space.id) else Place.Pinned(space.id), if (place is Place.Open) 0 else Int.MAX_VALUE) } }
                    }
                }
            TabPage.FOLDERS -> {
                val space = state.spaceOf(tab.id) ?: state.currentSpace
                Entry(tr("New folder", "Naujas aplankas"), Icons.Plus) { act { newFolder(browser, ui, space.id, moved) } }
                state.foldersOf(space).forEach { folder ->
                    Entry(folder.name, Icons.Folder) { act { browser.update { move(moved, Place.InFolder(folder.id)) } } }
                }
            }
        }
    }
}

@Composable
private fun SpaceEntry(
    space: Space,
    onClick: () -> Unit,
) = Entry(space.name, leading = { SpaceIcon(space.icon, LocalChrome.current.onPopup) }, onClick = onClick)

@Composable
fun FolderMenu(
    browser: Browser,
    ui: ScreenUi,
    folder: Folder,
    expanded: Boolean,
    onDismiss: () -> Unit,
) {
    fun act(action: () -> Unit) {
        onDismiss()
        action()
    }
    DropdownMenu(expanded, onDismiss) {
        Entry(tr("Name and icon", "Pavadinimas ir ikona"), Icons.Edit) { act { ui.sheet = Sheet.EditFolder(folder.id) } }
        Entry(tr("Unpack", "Išardyti"), Icons.Unfold) { act { browser.update { unpackFolder(folder.id) } } }
        Entry(tr("Delete with its tabs", "Ištrinti su skirtukais"), Icons.Trash) { act { ui.closeSeveral(browser, browser.state.tabsInside(folder.id).size) { deleteFolder(folder.id) } } }
    }
}

/** What can be done with a workspace. In a [narrow] sidebar also what has a place of its own in a wide one. */
@Composable
fun SpaceMenu(
    browser: Browser,
    ui: ScreenUi,
    space: Space,
    expanded: Boolean,
    narrow: Boolean = false,
    onDismiss: () -> Unit,
) {
    fun act(action: () -> Unit) {
        onDismiss()
        action()
    }
    val index = browser.state.spaces.indexOfFirst { it.id == space.id }
    DropdownMenu(expanded, onDismiss) {
        if (narrow && space.pinned.isNotEmpty()) {
            Entry(if (space.pinnedCollapsed) tr("Expand pinned tabs", "Išskleisti prisegtus") else tr("Collapse pinned tabs", "Suskleisti prisegtus"), Icons.Pin) { act { browser.update { foldPinned(space.id) } } }
        }
        Entry(tr("Theme", "Tema"), Icons.Palette) { act { ui.sheet = Sheet.Theme(space.id) } }
        Entry(tr("Name and icon", "Pavadinimas ir ikona"), Icons.Edit) { act { ui.sheet = Sheet.EditSpace(space.id) } }
        Entry(tr("New folder", "Naujas aplankas"), Icons.Folder) { act { newFolder(browser, ui, space.id, null) } }
        if (index > 0) Entry(tr("Move left", "Perkelti kairėn"), Icons.Back) { act { browser.update { moveSpace(space.id, index - 1) } } }
        if (index < browser.state.spaces.lastIndex) Entry(tr("Move right", "Perkelti dešinėn"), Icons.Forward) { act { browser.update { moveSpace(space.id, index + 1) } } }
        if (narrow) Entry(tr("New space", "Nauja erdvė"), Icons.Plus) { act { ui.sheet = Sheet.EditSpace(null) } }
        if (space.tabs.isNotEmpty()) {
            HorizontalDivider()
            Entry(tr("Close unpinned tabs", "Uždaryti neprisegtus"), Icons.Close) { act { ui.closeSeveral(browser, space.tabs.size) { closeOpenTabs(space.id) } } }
        }
        if (browser.state.spaces.size > 1) {
            HorizontalDivider()
            Entry(tr("Delete space", "Ištrinti erdvę"), Icons.Trash) { act { ui.sheet = Sheet.DeleteSpace(space.id) } }
        }
    }
}

/** Collapses the pinned items of a workspace, or shows them again. */
internal fun BrowserState.foldPinned(spaceId: String): BrowserState = editSpace(spaceId) { it.copy(pinnedCollapsed = !it.pinnedCollapsed) }

private fun newFolder(
    browser: Browser,
    ui: ScreenUi,
    spaceId: String,
    itemId: String?,
) {
    val folder = Folder(BrowserState.newId(), tr("New folder", "Naujas aplankas"))
    browser.update {
        val made = addFolder(folder, spaceId)
        if (itemId == null) made else made.move(itemId, Place.InFolder(folder.id))
    }
    ui.sheet = Sheet.EditFolder(folder.id)
}

private fun copyLink(
    context: Context,
    url: String,
) = context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(null, url))
