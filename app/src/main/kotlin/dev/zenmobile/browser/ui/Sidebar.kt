package dev.zenmobile.browser.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import dev.zenmobile.browser.AddressInput
import dev.zenmobile.browser.Browser
import dev.zenmobile.browser.model.Folder
import dev.zenmobile.browser.model.Space
import dev.zenmobile.browser.model.Tab
import dev.zenmobile.browser.model.closeOpenTabs
import dev.zenmobile.browser.model.editFolder
import dev.zenmobile.browser.model.fitsEssentials
import dev.zenmobile.browser.model.selectSpace
import dev.zenmobile.browser.model.selectTab
import dev.zenmobile.browser.model.shownContainer
import dev.zenmobile.browser.pages.Links
import dev.zenmobile.browser.pages.Page
import dev.zenmobile.browser.pages.Translation
import dev.zenmobile.browser.theme.ChromePaint
import dev.zenmobile.browser.tr
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Zen's sidebar: address, Essentials, then one swipeable page per workspace, and their icons. It is at
 * the [edge] of the screen. Without the [address] that and the buttons are in a toolbar above the page.
 */
@Composable
internal fun Sidebar(
    browser: Browser,
    ui: ScreenUi,
    pager: PagerState,
    paints: List<ChromePaint>,
    edge: SidebarEdge,
    address: Boolean,
    docked: Boolean,
    onToggle: () -> Unit,
    onPicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state = browser.state
    val drag = remember(browser, ui) { SidebarDrag(browser, ui.drop) }
    Box(modifier) {
        Column(Modifier.fillMaxSize()) {
            if (address) {
                NavigationRow(browser, ui, edge, onToggle, onPicked)
                AddressPill(browser, ui, Modifier.padding(horizontal = 8.dp), onShown = onPicked) { ui.address = AddressMode.Current }
            } else if (!docked) {
                // Over the page it covers the toolbar with this button.
                Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp), if (edge == SidebarEdge.LEFT) Arrangement.Start else Arrangement.End) {
                    IconButton(Icons.Sidebar, tr("Sidebar", "Šoninė juosta"), onClick = onToggle)
                }
            }
            Essentials(browser, drag, pager) { space -> EssentialTiles(browser, ui, drag, space, onPicked) }
            SpacePager(state.spaces, pager, paints, drag, Modifier.weight(1f)) { space -> SpacePage(browser, ui, drag, space, onPicked) }
            SpaceIcons(browser, ui, drag)
        }
        DragOverlay(browser, drag)
    }
}

/** A swipeable page for each workspace, in its own colours. */
@Composable
internal fun SpacePager(
    spaces: List<Space>,
    pager: PagerState,
    paints: List<ChromePaint>,
    drag: SidebarDrag,
    modifier: Modifier,
    content: @Composable (Space) -> Unit,
) = HorizontalPager(
    pager,
    modifier,
    key = { spaces.getOrNull(it)?.id ?: it },
    userScrollEnabled = drag.item == null,
) { index ->
    val space = spaces.getOrNull(index)
    if (space != null) ChromeTheme(paints[index]) { content(space) }
}

internal fun Browser.pick(
    tab: Tab,
    onPicked: () -> Unit,
) {
    update { selectTab(tab.id) }
    onPicked()
}

@Composable
fun IconButton(
    icon: ImageVector,
    description: String,
    enabled: Boolean = true,
    size: Dp = 44.dp,
    iconSize: Dp = 22.dp,
    tint: Color = LocalChrome.current.text,
    on: Boolean = false,
    onClick: () -> Unit,
) = Box(
    Modifier.size(size).clip(RowShape).then(if (on) Modifier.background(LocalChrome.current.mark.copy(alpha = 0.2f)) else Modifier).clickable(enabled = enabled, role = Role.Button, onClick = onClick),
    contentAlignment = Alignment.Center,
) {
    Icon(icon, description, Modifier.size(iconSize), tint = if (enabled) tint else tint.copy(alpha = tint.alpha * 0.35f))
}

@Composable
private fun NavigationRow(
    browser: Browser,
    ui: ScreenUi,
    edge: SidebarEdge,
    onToggle: () -> Unit,
    onPicked: () -> Unit,
) {
    val page = browser.page
    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp)) {
        if (edge == SidebarEdge.LEFT) {
            IconButton(Icons.Sidebar, tr("Sidebar", "Šoninė juosta"), onClick = onToggle)
            Spacer(Modifier.weight(1f))
        }
        // Else it is among the tabs.
        if (!browser.settings.newTabButton) IconButton(Icons.Plus, tr("New tab", "Naujas skirtukas")) { ui.address = AddressMode.NewTab }
        IconButton(Icons.Back, tr("Back", "Atgal"), page?.canGoBack == true) { page?.goBack() }
        IconButton(Icons.Forward, tr("Forward", "Pirmyn"), page?.canGoForward == true) { page?.goForward() }
        ReloadButton(page)
        TabMenuButton(browser, ui, onPicked)
        if (edge == SidebarEdge.RIGHT) {
            Spacer(Modifier.weight(1f))
            IconButton(Icons.Sidebar, tr("Sidebar", "Šoninė juosta"), onClick = onToggle)
        }
    }
}

/** The size of the buttons in the address bar, which are next to each other in little room. */
internal val PILL_BUTTON = 40.dp

/** Opens the menu of the tab on screen. */
@Composable
internal fun TabMenuButton(
    browser: Browser,
    ui: ScreenUi,
    onShown: () -> Unit = {},
) = Box {
    val tab = browser.state.selectedTab
    var menu by remember { mutableStateOf(false) }
    IconButton(Icons.More, tr("Tab menu", "Skirtuko meniu"), tab != null) { menu = true }
    if (tab != null) TabMenu(browser, ui, tab, menu, onShown) { menu = false }
}

@Composable
fun ReloadButton(page: Page?) {
    val loading = page != null && page.progress < 100
    IconButton(if (loading) Icons.Close else Icons.Reload, if (loading) tr("Stop", "Stabdyti") else tr("Reload", "Perkrauti"), page != null) {
        if (loading) page.stop() else page?.reload()
    }
}

/**
 * Shows where we are, and in what container when that needs telling; a tap opens the address dialog, one
 * on the lock tells about the site. The line along its bottom is loading progress. A page in a foreign
 * language has a button for translating it, and any site one for its desktop version; [onShown] is
 * called when they have something to show where the page is.
 */
@Composable
fun AddressPill(
    browser: Browser,
    ui: ScreenUi,
    modifier: Modifier = Modifier,
    onShown: () -> Unit = {},
    onClick: () -> Unit,
) = BoxWithConstraints(modifier.fillMaxWidth().height(44.dp)) {
    val colors = LocalChrome.current
    val haptics = LocalHapticFeedback.current
    val tab = browser.state.selectedTab
    val page = browser.page?.takeIf { it.tabId == tab?.id }
    val container = tab?.let { browser.state.shownContainer(it, !browser.settings.hideSpaceContainer) }
    val translation = page?.translation?.takeIf { browser.settings.engine.translate && it.now.stage != Translation.Stage.NONE }
    val floating = page?.takeIf { it.playing && browser.settings.floatButton && browser.pages.video.possible || browser.pages.video.isFrom(it.tabId) }
    val loaded by animateFloatAsState((browser.page?.progress ?: 100) / 100f, label = "loading")
    val address = (page?.address ?: tab?.url).orEmpty()
    val extensions = browser.pages.extensions
    val extension = extensions.owner(address)
    val host = extension?.name ?: AddressInput.site(address)
    val buttons = extensions.buttons(tab?.id)
    val others = listOf(floating != null, translation != null, buttons.isNotEmpty()).count { it }
    // It is in the tab's menu as well, so it is the one to go when the address would hardly be readable.
    val version = tab?.takeIf { page != null && Links.isWeb(page.address) && maxWidth - PILL_BUTTON * (others + 1) >= if (container == null) 120.dp else 144.dp }
    Row(
        Modifier
            .fillMaxSize()
            .clip(RowShape)
            .background(colors.element)
            .drawBehind {
                if (loaded < 1f) drawRect(colors.mark, Offset(0f, size.height - 2.dp.toPx()), Size(size.width * loaded, 2.dp.toPx()))
            }.clickable(role = Role.Button, onClickLabel = tr("Edit address", "Keisti adresą"), onClick = onClick)
            .padding(end = if (others == 0 && version == null) 12.dp else 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (host.isEmpty() || extension != null) {
            Box(Modifier.size(PILL_BUTTON), Alignment.Center) { Icon(if (extension != null) Icons.Puzzle else Icons.Search, null, Modifier.size(16.dp), tint = colors.faint) }
        } else {
            SiteButton(page, colors.faint) { if (tab != null) ui.sheet = Sheet.Site(tab.id) }
        }
        Text(
            host.ifEmpty { tr("Search or enter address", "Ieškok arba įvesk adresą") },
            Modifier.weight(1f),
            color = if (host.isEmpty()) colors.faint else colors.text,
            fontSize = 15.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (container != null) {
            Spacer(Modifier.width(8.dp))
            ContainerIcon(container, colors.text, 16.dp)
        }
        if (floating != null) {
            val out = browser.pages.video.isFrom(floating.tabId)
            IconButton(Icons.Picture, if (out) tr("Return the video to the page", "Grąžinti vaizdą į puslapį") else tr("Picture-in-picture", "Vaizdas vaizde"), size = PILL_BUTTON, iconSize = 20.dp, tint = if (out) colors.mark else colors.faint, on = out) { browser.pages.video.toggle(floating) }
        }
        if (translation != null) {
            TranslationButton(translation) {
                translation.open()
                onShown()
            }
        }
        if (version != null) {
            // The picture is of the version that is here, the description of what a tap does.
            IconButton(if (version.desktop) Icons.Computer else Icons.Phone, if (version.desktop) tr("Mobile version", "Mobili versija") else tr("Desktop version", "Kompiuterio versija"), size = PILL_BUTTON, iconSize = 20.dp, tint = if (version.desktop) colors.mark else colors.faint, on = version.desktop) {
                haptics.performHapticFeedback(if (version.desktop) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn)
                browser.showDesktop(version, !version.desktop)
                onShown()
            }
        }
        // Without a page they would do something to one that is out of sight.
        if (buttons.isNotEmpty()) ExtensionsButton(extensions, if (tab == null) emptyList() else buttons, ui)
    }
}

@Composable
private fun TranslationButton(
    translation: Translation,
    onClick: () -> Unit,
) {
    val colors = LocalChrome.current
    val now = translation.now
    if (now.stage == Translation.Stage.LOADING) {
        Box(Modifier.size(PILL_BUTTON).clip(RowShape).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = tr("Translating", "Verčiama") }, contentAlignment = Alignment.Center) {
            CircularProgressIndicator(Modifier.size(18.dp), colors.mark, strokeWidth = 2.dp)
        }
    } else {
        val done = now.stage == Translation.Stage.DONE
        IconButton(Icons.Language, if (done) translatedText(now) else tr("Translate page", "Versti puslapį"), size = PILL_BUTTON, iconSize = 20.dp, tint = if (done) colors.mark else colors.faint, on = done, onClick = onClick)
    }
}

/**
 * The Essentials of the workspace on screen. Swiping to one with another container slides its
 * Essentials in with it; between workspaces that share them they stay in place, as in Zen.
 */
@Composable
internal fun Essentials(
    browser: Browser,
    drag: SidebarDrag,
    pager: PagerState,
    tiles: @Composable (Space) -> Unit,
) {
    val spaces = browser.state.spaces
    val pages by remember(pager) { derivedStateOf { pager.position.let { listOf(floor(it).toInt(), ceil(it).toInt()) } } }
    val shown = pages.map { spaces[it.coerceIn(spaces.indices)] }.distinctBy { it.container }
    Layout(
        { shown.forEach { space -> key(space.container) { tiles(space) } } },
        Modifier.fillMaxWidth().clipToBounds().dropZone(drag, DropZone.Essentials),
    ) { measurables, constraints ->
        val groups = measurables.map { it.measure(constraints) }
        val passed = pager.position.let { it - floor(it) }
        val width = constraints.maxWidth
        layout(width, lerp(groups.first().height, groups.last().height, passed)) {
            groups.forEachIndexed { index, group -> group.place(if (groups.size == 1) 0 else ((index - passed) * width).roundToInt(), 0) }
        }
    }
}

/** Where the workspaces are, in pages: 1.5 is halfway from the second to the third. */
private val PagerState.position: Float get() = currentPage + currentPageOffsetFraction

@Composable
private fun EssentialTiles(
    browser: Browser,
    ui: ScreenUi,
    drag: SidebarDrag,
    space: Space,
    onPicked: () -> Unit,
) {
    val state = browser.state
    val colors = LocalChrome.current
    val tiles = remember(state, space) { state.essentialRows(space) }
    Column(
        Modifier.fillMaxWidth().padding(8.dp).animateContentSize(tween(300)),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (tiles.isEmpty() && drag.item?.let(state::fitsEssentials) == true) {
            Box(Modifier.fillMaxWidth().height(TILE).background(colors.element, TileShape), contentAlignment = Alignment.Center) {
                Text(tr("Add to Essentials", "Įdėti į Essentials"), color = colors.faint, fontSize = 13.sp)
            }
        }
        // Zen's columns are at least 23.7 % wide, so four fit; fewer tiles stretch.
        tiles.chunked(4).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { tile ->
                    // An open menu stays with its tab when the computer changes their order.
                    key(tile.key) {
                        when (tile) {
                            is SidebarRow.TabRow -> Essential(browser, ui, drag, tile.tab, Modifier.weight(1f), onPicked)
                            is SidebarRow.SplitRow -> EssentialSplit(browser, ui, drag, tile, Modifier.weight(1f), onPicked)
                            is SidebarRow.FolderRow -> Unit
                        }
                    }
                }
                if (tiles.size > 4) repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

private val TILE = 52.dp

/** Not to be [pulled] where the Essentials themselves scroll. */
@Composable
internal fun Essential(
    browser: Browser,
    ui: ScreenUi,
    drag: SidebarDrag,
    tab: Tab,
    modifier: Modifier,
    onPicked: () -> Unit,
    height: Dp = TILE,
    pulled: Boolean = true,
) {
    val colors = LocalChrome.current
    val shown = browser.state.selectedTab?.id == tab.id
    val awake = shown || browser.pages.isLive(tab.id)
    val pull = remember { SleepPull() }
    val icon = browser.pages.icon(tab.iconUrl)
    var menu by remember { mutableStateOf(false) }
    val touch = remember { MutableInteractionSource() }
    Box(modifier) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(height)
                .shrinking(touch, 0.97f)
                .clip(TileShape)
                .background(colors.element)
                .marked(browser.state.shownContainer(tab, !browser.settings.hideSpaceContainer), colors.text)
                .dropZone(drag, DropZone.Item(tab.id))
                .then(if (pulled) Modifier.pulledToSleep(pull, awake) { browser.putToSleep(tab.id) } else Modifier)
                .clickable(touch, null, role = Role.Tab) { browser.pick(tab, onPicked) }
                .semantics {
                    contentDescription = tab.name
                    selected = shown
                    if (awake) {
                        customActions = listOf(
                            CustomAccessibilityAction(tr("Unload", "Užmigdyti")) {
                                browser.putToSleep(tab.id)
                                true
                            },
                        )
                    }
                }.dragItem(drag, tab.id) { menu = true },
            contentAlignment = Alignment.Center,
        ) {
            if (shown) ShownTile(icon)
            val face = @Composable { TabIcon(browser, tab, awake, 22.dp, asleep = 0.7f) }
            if (pulled) PulledTile(pull, awake, face) else face()
        }
        TabMenu(browser, ui, tab, menu, onPicked) { menu = false }
    }
}

/** A split of Essentials: one tile with the icon of each tab. */
@Composable
private fun EssentialSplit(
    browser: Browser,
    ui: ScreenUi,
    drag: SidebarDrag,
    row: SidebarRow.SplitRow,
    modifier: Modifier,
    onPicked: () -> Unit,
) {
    val current = browser.state.selectedTab?.id
    val active = row.tabs.firstOrNull { it.id == current }
    val awake = active != null || row.tabs.any { browser.pages.isLive(it.id) }
    val pull = remember { SleepPull() }
    Box(
        modifier
            .height(TILE)
            .clip(TileShape)
            .background(LocalChrome.current.element)
            .dropZone(drag, DropZone.Item(row.id))
            .pulledToSleep(pull, awake) { browser.putToSleep(row.tabs.first().id) },
    ) {
        if (active != null) ShownTile(browser.pages.icon(active.iconUrl))
        PulledTile(pull, awake) {
            Column(Modifier.fillMaxSize().padding(GLOW_EDGE)) {
                row.tabs.chunked(2).forEach { line ->
                    Row(Modifier.weight(1f)) {
                        line.forEach { tab ->
                            key(tab.id) {
                                SplitPart(browser, ui, drag, row.id, tab, tab == active, Modifier.weight(1f), onPicked) {
                                    TabIcon(browser, tab, active != null || browser.pages.isLive(tab.id), if (row.tabs.size == 2) 20.dp else 15.dp, asleep = 0.7f)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private val PartShape = RoundedCornerShape(9.dp)

/** One tab of a split. Taps and the menu are its own; dragging moves the whole split. A tab alone may be its own only part. */
@Composable
internal fun SplitPart(
    browser: Browser,
    ui: ScreenUi,
    drag: SidebarDrag,
    splitId: String,
    tab: Tab,
    active: Boolean,
    modifier: Modifier,
    onPicked: () -> Unit,
    content: @Composable () -> Unit,
) {
    val colors = LocalChrome.current
    var menu by remember { mutableStateOf(false) }
    val touch = remember { MutableInteractionSource() }
    Box(modifier) {
        Box(
            Modifier
                .fillMaxSize()
                .shrinking(touch, 0.97f)
                .clip(PartShape)
                .background(if (active) colors.selected else Color.Transparent)
                .marked(browser.state.shownContainer(tab, !browser.settings.hideSpaceContainer), colors.text)
                .clickable(touch, ripple(), role = Role.Tab) { browser.pick(tab, onPicked) }
                .semantics {
                    contentDescription = tab.name
                    selected = active
                }.dragItem(drag, splitId) { menu = true },
            contentAlignment = Alignment.Center,
        ) { content() }
        TabMenu(browser, ui, tab, menu, onPicked) { menu = false }
    }
}

/** A little smaller while pressed. */
@Composable
private fun Modifier.shrinking(
    touch: InteractionSource,
    to: Float,
): Modifier {
    val pressed by touch.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) to else 1f, tween(100), label = "press")
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

private val GLOW_EDGE = 2.dp
private val GlowShape = RoundedCornerShape(12.dp)

/** What is behind the icon of the Essential on screen. */
@Composable
private fun ShownTile(icon: ImageBitmap?) {
    if (icon != null) Glow(icon)
    Box(Modifier.fillMaxSize().padding(GLOW_EDGE).background(Color.White.copy(alpha = if (LocalChrome.current.dark) 0.3f else 0.7f), GlowShape))
}

/** The site's own colours around the edge of its tile, as in Zen: its icon, large and blurred, with the middle cut out. */
@Composable
private fun Glow(icon: ImageBitmap) {
    Box(
        Modifier.fillMaxSize().drawWithCache {
            val edge = GLOW_EDGE.toPx()
            val middle = Path().apply { addOutline(GlowShape.createOutline(Size(size.width - 2 * edge, size.height - 2 * edge), layoutDirection, this@drawWithCache)) }
            middle.translate(Offset(edge, edge))
            onDrawWithContent { clipPath(middle, ClipOp.Difference) { this@onDrawWithContent.drawContent() } }
        },
    ) {
        Spacer(
            Modifier
                // Reaches past the tile, so that the blur doesn't fade towards its edge.
                .layout { measurable, constraints ->
                    val bleed = 40.dp.roundToPx()
                    val placeable = measurable.measure(Constraints.fixed(constraints.maxWidth + 2 * bleed, constraints.maxHeight + 2 * bleed))
                    layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(-bleed, -bleed) }
                }.blur(34.dp, BlurredEdgeTreatment.Unbounded)
                .drawBehind {
                    val side = size.minDimension
                    val around = ceil((size.maxDimension / side - 1) / 2).toInt()
                    for (i in -around..around) {
                        val place = center - Offset(side / 2, side / 2) + if (size.width > size.height) Offset(i * side, 0f) else Offset(0f, i * side)
                        drawImage(icon, dstOffset = place.round(), dstSize = IntSize(side.roundToInt(), side.roundToInt()))
                    }
                },
        )
    }
}

@Composable
private fun SpacePage(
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
        8.dp,
        name = { SpaceName(browser, ui, drag, space) },
        line = { place ->
            Row(place.fillMaxWidth().height(28.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).padding(horizontal = 6.dp).height(1.dp).background(colors.line))
                if (space.tabs.isNotEmpty()) {
                    Text(
                        tr("Clear", "Išvalyti"),
                        Modifier.clip(RowShape).clickable(role = Role.Button) { ui.closeSeveral(browser, space.tabs.size) { closeOpenTabs(space.id) } }.padding(horizontal = 8.dp, vertical = 5.dp),
                        color = colors.faint,
                        fontSize = 12.sp,
                    )
                }
            }
        },
        newTab = { place -> NewTabLine(place) { ui.address = AddressMode.NewTab } },
    ) { row, pinned -> Line(browser, ui, drag, row, space.selected, pinned, onPicked) }
}

/** What a workspace has, one under another: its [name], pinned items, a [line], open tabs, and the [newTab] button where the user wants it. */
@Composable
internal fun SpaceList(
    browser: Browser,
    drag: SidebarDrag,
    space: Space,
    padding: Dp,
    name: @Composable () -> Unit,
    line: @Composable (Modifier) -> Unit,
    newTab: @Composable (Modifier) -> Unit,
    row: @Composable (SidebarRow, pinned: Boolean) -> Unit,
) {
    val state = browser.state
    val list = rememberLazyListState()
    val area = remember { arrayOf(Rect.Zero) }
    val pinned = remember(state, space) { state.pinnedRows(space) }
    val open = remember(state, space) { state.openRows(space) }
    val button = browser.settings.newTabButton
    val onTop = browser.settings.newTabButtonOnTop
    if (space.id == state.currentSpaceId) ScrollWhileDragging(drag, list) { area[0] }
    ShowSelected(list, space.selected) { lineShowing(space.selected, pinned, open, between = if (button && onTop) 2 else 1) }
    LazyColumn(
        Modifier.fillMaxSize().dropZone(drag, DropZone.OpenEnd(space.id)).onGloballyPositioned { area[0] = it.boundsInRoot() },
        list,
        PaddingValues(start = padding, end = padding, bottom = 24.dp),
    ) {
        item("name") { name() }
        items(pinned, { it.key }) { Box(Modifier.animateItem()) { row(it, true) } }
        item("line") { line(Modifier.dropZone(drag, DropZone.PinnedEnd(space.id))) }
        if (button && onTop) item("new") { newTab(Modifier.dropZone(drag, DropZone.OpenStart(space.id))) }
        items(open, { it.key }) { Box(Modifier.animateItem()) { row(it, false) } }
        // Below the tabs it is part of the empty rest of the list for what is dropped there.
        if (button && !onTop) item("new") { newTab(Modifier.animateItem()) }
    }
}

/** When the workspace shows another tab, its [line] is scrolled into view, as in Zen. Where the user scrolls to is left alone. */
@Composable
private fun ShowSelected(
    list: LazyListState,
    selected: String?,
    line: () -> Int?,
) {
    var last by rememberSaveable { mutableStateOf<String?>(null) }
    val place by rememberUpdatedState(line)
    LaunchedEffect(selected) {
        if (selected == null || selected == last) return@LaunchedEffect
        val moving = last != null
        last = selected
        // Only then the list has the lines it was just given.
        withFrameNanos {}
        list.reveal(place() ?: return@LaunchedEffect, moving)
    }
}

/** Scrolls no further than needed; to a line that is far away, so that some of those before it are seen too. */
private suspend fun LazyListState.reveal(
    index: Int,
    moving: Boolean,
) {
    val bottom = layoutInfo.viewportEndOffset - layoutInfo.afterContentPadding
    val line = layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
    if (line == null) {
        if (moving) animateScrollToItem(index, -bottom / 3) else scrollToItem(index, -bottom / 3)
        return
    }
    val hidden = if (line.offset < 0) line.offset else (line.offset + line.size - bottom).coerceAtLeast(0)
    if (moving) animateScrollBy(hidden.toFloat()) else scrollBy(hidden.toFloat())
}

@Composable
private fun NewTabLine(
    modifier: Modifier,
    onClick: () -> Unit,
) = Row(
    modifier.fillMaxWidth().height(44.dp).clip(RowShape).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    val colors = LocalChrome.current
    Icon(Icons.Plus, null, Modifier.size(18.dp), tint = colors.faint)
    Spacer(Modifier.width(10.dp))
    Text(tr("New tab", "Naujas skirtukas"), color = colors.faint, fontSize = 15.sp)
}

/** [current] is the tab the workspace shows. */
@Composable
private fun Line(
    browser: Browser,
    ui: ScreenUi,
    drag: SidebarDrag,
    row: SidebarRow,
    current: String?,
    pinned: Boolean,
    onPicked: () -> Unit,
) = when (row) {
    is SidebarRow.FolderRow -> FolderLine(browser, ui, drag, row.folder, row.depth)
    is SidebarRow.TabRow -> TabLine(browser, ui, drag, row.tab, row.depth, current == row.id, pinned, onPicked)
    is SidebarRow.SplitRow -> SplitLine(browser, ui, drag, row, current, pinned, onPicked)
}

@Composable
private fun SpaceName(
    browser: Browser,
    ui: ScreenUi,
    drag: SidebarDrag,
    space: Space,
) {
    val colors = LocalChrome.current
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(RowShape)
            .dropZone(drag, DropZone.PinnedStart(space.id))
            .clickable(enabled = space.pinned.isNotEmpty(), onClickLabel = tr("Collapse or expand pinned tabs", "Suskleisti arba išskleisti prisegtus")) {
                browser.update { foldPinned(space.id) }
            }.padding(start = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SpaceIcon(space.icon, colors.text, 18.dp)
        Spacer(Modifier.width(10.dp))
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Text(
                space.name,
                Modifier.weight(1f, fill = false),
                color = colors.text,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (space.pinned.isNotEmpty()) FoldArrow(space.pinnedCollapsed, Modifier.padding(start = 4.dp))
        }
        Box {
            IconButton(Icons.More, tr("Space menu", "Erdvės meniu"), iconSize = 20.dp, tint = colors.faint) { menu = true }
            SpaceMenu(browser, ui, space, menu) { menu = false }
        }
    }
}

@Composable
internal fun FoldArrow(
    collapsed: Boolean,
    modifier: Modifier = Modifier,
) {
    val turn by animateFloatAsState(if (collapsed) 0f else 90f, label = "fold")
    Icon(Icons.Chevron, null, modifier.size(14.dp).graphicsLayer { rotationZ = turn }, tint = LocalChrome.current.faint)
}

@Composable
private fun FolderLine(
    browser: Browser,
    ui: ScreenUi,
    drag: SidebarDrag,
    folder: Folder,
    depth: Int,
) {
    val colors = LocalChrome.current
    var menu by remember { mutableStateOf(false) }
    Box(Modifier.padding(start = 16.dp * depth, top = 1.dp, bottom = 1.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(44.dp)
                .clip(RowShape)
                .dropZone(drag, DropZone.Item(folder.id))
                .clickable(role = Role.Button, onClickLabel = if (folder.collapsed) tr("Expand", "Išskleisti") else tr("Collapse", "Suskleisti")) {
                    browser.update { editFolder(folder.id) { it.copy(collapsed = !it.collapsed) } }
                }.dragItem(drag, folder.id) { menu = true }
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (folder.icon == null) Icon(Icons.Folder, null, Modifier.size(20.dp), tint = colors.text) else SpaceIcon(folder.icon, colors.text, 18.dp)
            Spacer(Modifier.width(10.dp))
            Text(folder.name, Modifier.weight(1f), color = colors.text, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            FoldArrow(folder.collapsed)
        }
        FolderMenu(browser, ui, folder, menu) { menu = false }
    }
}

@Composable
private fun TabLine(
    browser: Browser,
    ui: ScreenUi,
    drag: SidebarDrag,
    tab: Tab,
    depth: Int,
    shown: Boolean,
    pinned: Boolean,
    onPicked: () -> Unit,
) {
    val colors = LocalChrome.current
    var menu by remember { mutableStateOf(false) }
    val live = browser.pages.isLive(tab.id)
    val touch = remember { MutableInteractionSource() }
    Box(Modifier.padding(start = 16.dp * depth, top = 1.dp, bottom = 1.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(44.dp)
                .shrinking(touch, 0.985f)
                .clip(RowShape)
                .background(if (shown) colors.selected else Color.Transparent)
                .marked(browser.state.shownContainer(tab, !browser.settings.hideSpaceContainer), colors.text)
                .dropZone(drag, DropZone.Item(tab.id))
                .clickable(touch, ripple(), role = Role.Tab) { browser.pick(tab, onPicked) }
                .semantics { selected = shown }
                .dragItem(drag, tab.id) { menu = true }
                .padding(start = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TabFace(browser, tab, live || shown, 10.dp)
            if (pinned && !live) Spacer(Modifier.width(12.dp)) else EndButton(browser, tab, pinned, 44.dp)
        }
        TabMenu(browser, ui, tab, menu, onPicked) { menu = false }
    }
}

/** A tab's icon: fainter while it isn't [awake], and with a sign while it plays. */
@Composable
internal fun TabIcon(
    browser: Browser,
    tab: Tab,
    awake: Boolean,
    size: Dp = 18.dp,
    asleep: Float = 0.6f,
) = Box {
    Box(Modifier.graphicsLayer { alpha = if (awake) 1f else asleep }) { SiteIcon(tab, browser.pages.icon(tab.iconUrl), size) }
    if (browser.pages.isLive(tab.id) && browser.pages.isPlaying(tab.id)) {
        val colors = LocalChrome.current
        Box(Modifier.align(Alignment.BottomEnd).offset(6.dp, 5.dp).size(14.dp).background(colors.popup, CircleShape), contentAlignment = Alignment.Center) {
            Icon(Icons.Sound, tr("Playing", "Groja"), Modifier.size(10.dp), tint = colors.onPopup)
        }
    }
}

/** A tab's icon and, when [named], its name; dimmed while it isn't loaded. */
@Composable
private fun RowScope.TabFace(
    browser: Browser,
    tab: Tab,
    awake: Boolean,
    gap: Dp,
    named: Boolean = true,
) {
    val colors = LocalChrome.current
    TabIcon(browser, tab, awake)
    if (!named) return
    Spacer(Modifier.width(gap))
    Text(
        tab.name,
        Modifier.weight(1f),
        color = if (awake) colors.text else colors.text.copy(alpha = colors.text.alpha * 0.75f),
        fontSize = 15.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** A pinned tab is put to sleep, not lost. */
@Composable
private fun EndButton(
    browser: Browser,
    tab: Tab,
    pinned: Boolean,
    size: Dp,
) {
    val faint = LocalChrome.current.faint
    if (pinned) {
        IconButton(Icons.Minus, tr("Reset and unload", "Grąžinti ir užmigdyti"), size = size, iconSize = 16.dp, tint = faint) { browser.resetPinned(tab.id) }
    } else {
        IconButton(Icons.Close, tr("Close", "Uždaryti"), size = size, iconSize = 16.dp, tint = faint) { browser.close(tab.id) }
    }
}

private val PART_BUTTON = 32.dp

/** The least width of a part with a name; in a narrower one next to nothing would be left of it. */
private val NAMED_PART = 60.dp

/** Tabs shown side by side: one line with a part for each. */
@Composable
private fun SplitLine(
    browser: Browser,
    ui: ScreenUi,
    drag: SidebarDrag,
    row: SidebarRow.SplitRow,
    current: String?,
    pinned: Boolean,
    onPicked: () -> Unit,
) {
    val colors = LocalChrome.current
    val shown = row.tabs.any { it.id == current }
    BoxWithConstraints(
        Modifier
            .padding(start = 16.dp * row.depth, top = 1.dp, bottom = 1.dp)
            .fillMaxWidth()
            .height(44.dp)
            .clip(RowShape)
            // Fainter than an ordinary line: the tab in use has the same colour once more on top.
            .background(if (shown) colors.selected.copy(alpha = colors.selected.alpha * 0.6f) else Color.Transparent)
            .dropZone(drag, DropZone.Item(row.id))
            .padding(3.dp),
    ) {
        val room = maxWidth / row.tabs.size
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            row.tabs.forEachIndexed { index, tab ->
                val active = tab.id == current
                if (index > 0) {
                    val edge = active || row.tabs[index - 1].id == current
                    Box(Modifier.size(1.dp, 18.dp).background(if (edge) Color.Transparent else colors.line))
                }
                key(tab.id) {
                    SplitPart(browser, ui, drag, row.id, tab, active, Modifier.weight(1f), onPicked) {
                        val named = room - (if (active) PART_BUTTON else 0.dp) >= NAMED_PART
                        Row(
                            Modifier.fillMaxSize().padding(start = if (named) 9.dp else 0.dp, end = if (named && !active) 6.dp else 0.dp),
                            if (named) Arrangement.Start else Arrangement.SpaceEvenly,
                            Alignment.CenterVertically,
                        ) {
                            TabFace(browser, tab, shown || browser.pages.isLive(tab.id), 8.dp, named)
                            if (active) EndButton(browser, tab, pinned, PART_BUTTON)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SpaceIcons(
    browser: Browser,
    ui: ScreenUi,
    drag: SidebarDrag,
) {
    val colors = LocalChrome.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(Icons.Settings, tr("Settings", "Nustatymai"), tint = colors.faint) { ui.sheet = Sheet.Settings() }
        DownloadsButton(browser.downloads, colors.faint) { ui.sheet = Sheet.Downloads }
        Row(Modifier.weight(1f), Arrangement.Center) {
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                browser.state.spaces.forEach { SpaceButton(browser, drag, it) }
            }
        }
        IconButton(Icons.Plus, tr("New space", "Nauja erdvė"), tint = colors.faint) { ui.sheet = Sheet.EditSpace(null) }
    }
}

internal val SPACE_BUTTON = 44.dp

/** Goes to the workspace. Tabs can be dropped on it. */
@Composable
internal fun SpaceButton(
    browser: Browser,
    drag: SidebarDrag,
    space: Space,
) {
    val current = space.id == browser.state.currentSpaceId
    val strength by animateFloatAsState(if (current) 1f else 0.45f, label = "current")
    Box(
        Modifier
            .size(SPACE_BUTTON)
            .clip(RowShape)
            .dropZone(drag, DropZone.SpaceIcon(space.id))
            .clickable(role = Role.Tab) { browser.update { selectSpace(space.id) } }
            .semantics {
                contentDescription = space.name
                selected = current
            }.graphicsLayer { alpha = strength },
        contentAlignment = Alignment.Center,
    ) { SpaceIcon(space.icon, LocalChrome.current.text, 20.dp) }
}
