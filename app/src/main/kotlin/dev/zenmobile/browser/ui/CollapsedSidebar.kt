package dev.zenmobile.browser.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.zenmobile.browser.Browser
import dev.zenmobile.browser.model.Folder
import dev.zenmobile.browser.model.Space
import dev.zenmobile.browser.model.editFolder
import dev.zenmobile.browser.model.fitsEssentials
import dev.zenmobile.browser.theme.ChromePaint
import dev.zenmobile.browser.tr
import kotlin.math.roundToInt

/** On each side of the icons. */
private val SIDE = 6.dp

/** With the gap to the next one it is as high as a finger needs. */
private val CELL = 46.dp
private val ESSENTIAL = 48.dp

/**
 * Zen's collapsed sidebar: everything the wide one has, but only as icons one under another. Names are
 * for screen readers, and in the menus that a long press opens.
 */
@Composable
internal fun CollapsedSidebar(
    browser: Browser,
    ui: ScreenUi,
    pager: PagerState,
    paints: List<ChromePaint>,
    docked: Boolean,
    onToggle: () -> Unit,
    onPicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val drag = remember(browser, ui) { SidebarDrag(browser, ui.drop, stacked = true) }
    BoxWithConstraints(modifier) {
        // On a low screen the tabs need room between the parts that are always there; on a very low one all of it is scrolled.
        val most = maxHeight
        val low = most < 480.dp
        Column(Modifier.fillMaxSize().then(if (low) Modifier.verticalScroll(rememberScrollState()) else Modifier), horizontalAlignment = Alignment.CenterHorizontally) {
            // Over the page it covers the toolbar with this button.
            if (!docked) Box(Modifier.padding(top = 4.dp)) { IconButton(Icons.Sidebar, tr("Sidebar", "Šoninė juosta"), onClick = onToggle) }
            Essentials(browser, drag, pager) { space -> EssentialIcons(browser, ui, drag, space, Modifier.heightIn(max = most * 0.3f), onPicked) }
            SpacePager(browser.state.spaces, pager, paints, drag, if (low) Modifier.height(most * 0.6f) else Modifier.weight(1f)) { space -> SpaceIconList(browser, ui, drag, space, onPicked) }
            SpaceButtons(browser, drag, Modifier.padding(top = 4.dp).heightIn(max = most * 0.3f))
            Column(Modifier.padding(bottom = 4.dp)) {
                DownloadsButton(browser.downloads, LocalChrome.current.faint) { ui.sheet = Sheet.Downloads }
                IconButton(Icons.Settings, tr("Settings", "Nustatymai"), tint = LocalChrome.current.faint) { ui.sheet = Sheet.Settings() }
            }
        }
        DragOverlay(browser, drag)
    }
}

@Composable
private fun EssentialIcons(
    browser: Browser,
    ui: ScreenUi,
    drag: SidebarDrag,
    space: Space,
    modifier: Modifier,
    onPicked: () -> Unit,
) {
    val state = browser.state
    val colors = LocalChrome.current
    val rows = remember(state, space) { state.essentialRows(space) }
    Column(
        modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = SIDE, vertical = 8.dp).animateContentSize(tween(300)),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (rows.isEmpty() && drag.item?.let(state::fitsEssentials) == true) {
            Box(Modifier.fillMaxWidth().height(ESSENTIAL).background(colors.element, TileShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Star, tr("Add to Essentials", "Įdėti į Essentials"), Modifier.size(20.dp), tint = colors.faint)
            }
        }
        rows.forEach { row ->
            key(row.key) {
                when (row) {
                    is SidebarRow.TabRow -> Essential(browser, ui, drag, row.tab, Modifier, onPicked, ESSENTIAL, pulled = false)
                    is SidebarRow.SplitRow -> SplitIcons(browser, ui, drag, row, state.selectedTab?.id, colors.element, onPicked)
                    is SidebarRow.FolderRow -> Unit
                }
            }
        }
    }
}

@Composable
private fun SpaceIconList(
    browser: Browser,
    ui: ScreenUi,
    drag: SidebarDrag,
    space: Space,
    onPicked: () -> Unit,
) {
    val colors = LocalChrome.current
    SpaceList(
        browser,
        drag,
        space,
        SIDE,
        name = { SpaceMenuButton(browser, ui, drag, space) },
        line = { place -> Box(place.fillMaxWidth().height(17.dp).padding(horizontal = 10.dp, vertical = 8.dp).background(colors.line)) },
        newTab = { place ->
            Box(
                place.fillMaxWidth().height(CELL).clip(RowShape).clickable(role = Role.Button) { ui.address = AddressMode.NewTab },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Plus, tr("New tab", "Naujas skirtukas"), Modifier.size(20.dp), tint = colors.faint) }
        },
    ) { row, _ ->
        Box(Modifier.padding(vertical = 1.dp)) {
            when (row) {
                is SidebarRow.TabRow -> {
                    val shown = row.id == space.selected
                    SplitPart(browser, ui, drag, row.id, row.tab, shown, Modifier.fillMaxWidth().height(CELL).dropZone(drag, DropZone.Item(row.id)), onPicked) {
                        TabIcon(browser, row.tab, shown || browser.pages.isLive(row.id), 20.dp)
                    }
                }
                is SidebarRow.SplitRow -> SplitIcons(browser, ui, drag, row, space.selected, Color.Transparent, onPicked)
                is SidebarRow.FolderRow -> FolderIcon(browser, ui, drag, row.folder)
            }
        }
    }
}

/** Stands for the workspace's name: faint, because its icon is once more at the bottom. */
@Composable
private fun SpaceMenuButton(
    browser: Browser,
    ui: ScreenUi,
    drag: SidebarDrag,
    space: Space,
) = Box(Modifier.fillMaxWidth().height(CELL).dropZone(drag, DropZone.PinnedStart(space.id))) {
    var menu by remember { mutableStateOf(false) }
    Box(
        Modifier.fillMaxSize().clip(RowShape).clickable(role = Role.Button) { menu = true }.semantics { contentDescription = tr("“${space.name}” space menu", "Erdvės „${space.name}“ meniu") },
        contentAlignment = Alignment.Center,
    ) { SpaceIcon(space.icon, LocalChrome.current.faint, 18.dp) }
    SpaceMenu(browser, ui, space, menu, narrow = true) { menu = false }
}

@Composable
private fun FolderIcon(
    browser: Browser,
    ui: ScreenUi,
    drag: SidebarDrag,
    folder: Folder,
) = Box {
    val colors = LocalChrome.current
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier
            .fillMaxWidth()
            .height(CELL)
            .clip(RowShape)
            .dropZone(drag, DropZone.Item(folder.id))
            .clickable(role = Role.Button, onClickLabel = if (folder.collapsed) tr("Expand", "Išskleisti") else tr("Collapse", "Suskleisti")) {
                browser.update { editFolder(folder.id) { it.copy(collapsed = !it.collapsed) } }
            }.semantics { contentDescription = tr("Folder “${folder.name}”", "Aplankas „${folder.name}“") }
            .dragItem(drag, folder.id) { menu = true },
        Arrangement.Center,
        Alignment.CenterVertically,
    ) {
        if (folder.icon == null) Icon(Icons.Folder, null, Modifier.size(20.dp), tint = colors.text) else SpaceIcon(folder.icon, colors.text, 18.dp)
        FoldArrow(folder.collapsed)
    }
    FolderMenu(browser, ui, folder, menu) { menu = false }
}

/** Tabs shown side by side: their icons in one frame. [current] is the tab in use. */
@Composable
private fun SplitIcons(
    browser: Browser,
    ui: ScreenUi,
    drag: SidebarDrag,
    row: SidebarRow.SplitRow,
    current: String?,
    background: Color,
    onPicked: () -> Unit,
) {
    val colors = LocalChrome.current
    val shown = row.tabs.any { it.id == current }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RowShape)
            // Fainter than a tab alone: the one in use has the same colour once more on top.
            .background(if (shown) colors.selected.copy(alpha = colors.selected.alpha * 0.6f) else background)
            .border(1.5.dp, colors.line, RowShape)
            .dropZone(drag, DropZone.Item(row.id))
            .padding(3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        row.tabs.forEachIndexed { index, tab ->
            if (index > 0) Box(Modifier.size(18.dp, 1.dp).background(colors.line))
            key(tab.id) {
                SplitPart(browser, ui, drag, row.id, tab, tab.id == current, Modifier.fillMaxWidth().height(CELL), onPicked) {
                    TabIcon(browser, tab, shown || browser.pages.isLive(tab.id), 20.dp)
                }
            }
        }
    }
}

/** The workspaces one under another; the current one is always in view. */
@Composable
private fun SpaceButtons(
    browser: Browser,
    drag: SidebarDrag,
    modifier: Modifier,
) {
    val state = browser.state
    val scroll = rememberScrollState()
    val each = with(LocalDensity.current) { SPACE_BUTTON.toPx() }
    val current = state.spaces.indexOf(state.currentSpace)
    LaunchedEffect(current, scroll.maxValue) { scroll.animateScrollTo((each * (current + 0.5f) - scroll.viewportSize / 2f).roundToInt()) }
    Column(modifier.verticalScroll(scroll)) { state.spaces.forEach { SpaceButton(browser, drag, it) } }
}
