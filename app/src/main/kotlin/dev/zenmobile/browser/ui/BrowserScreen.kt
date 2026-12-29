package dev.zenmobile.browser.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import dev.zenmobile.browser.Browser
import dev.zenmobile.browser.Message
import dev.zenmobile.browser.model.BrowserState
import dev.zenmobile.browser.model.Space
import dev.zenmobile.browser.model.selectSpace
import dev.zenmobile.browser.model.splitOf
import dev.zenmobile.browser.settings.Settings.Layout
import dev.zenmobile.browser.theme.ChromePaint
import dev.zenmobile.browser.theme.chromePaint
import dev.zenmobile.browser.theme.drawChrome
import dev.zenmobile.browser.tr
import dev.zenmobile.browser.ui.settings.DefaultBrowserQuestion
import dev.zenmobile.browser.ui.settings.SettingsPane
import dev.zenmobile.browser.ui.settings.SettingsScreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What is open over the page. */
class ScreenUi {
    var address by mutableStateOf<AddressMode?>(null)
    internal var sheet by mutableStateOf<Sheet?>(null)
    val drop = PageDrop()

    /** Closes [count] tabs with a [change]; when there are several and the user wants so, asks first. */
    fun closeSeveral(
        browser: Browser,
        count: Int,
        change: BrowserState.() -> BrowserState,
    ) {
        if (count > 1 && browser.settings.askBeforeClosing) sheet = Sheet.CloseTabs(count, change) else browser.update(change)
    }
}

/**
 * The page with Zen's frame around it. On a wide screen (an unfolded phone) the sidebar stands next
 * to the page, and the address is in it or in a toolbar above the page; on a narrow one it slides over
 * it, and a toolbar with the address is at the bottom. The user may want the sidebar at the right, the
 * toolbar at the top, and either of them out of sight. The settings cover it all.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BrowserScreen(browser: Browser) {
    val state = browser.state
    val ui = remember { ScreenUi() }
    val systemDark = isSystemInDarkTheme()
    val paints = spacePaints(state.spaces, systemDark)
    // A paint keeps its picture for one size; the sliding sidebar is smaller than the screen.
    val drawerPaints = spacePaints(state.spaces, systemDark)
    val pager = remember { PagerState(state.spaces.indexOf(state.currentSpace)) { browser.state.spaces.size } }
    FollowSpace(browser, pager)
    val paint = paints[pager.targetPage.coerceIn(paints.indices)]
    val page = browser.page
    // There is only room for the page in the small window.
    val small = inSmallWindow(browser)
    val fullscreen = page?.fullscreen == true || small
    val over = browser.peekPage
    SystemBars(paint.dark, fullscreen || over?.fullscreen == true)

    ChromeTheme(paint) {
        val inSettings = ui.sheet is Sheet.Settings
        BoxWithConstraints(Modifier.fillMaxSize().then(if (inSettings) Modifier.clearAndSetSemantics {} else Modifier)) {
            val layout = browser.settings.run { screenLayout(maxWidth, this.layout, sidebarDocked, toolbarHidden, toolbarOnTop) }
            val wide = layout.wide
            val low = maxHeight < 500.dp
            val docked = layout.docked
            val edge = if (browser.settings.sidebarOnRight) SidebarEdge.RIGHT else SidebarEdge.LEFT
            val toolbarOnTop = layout.toolbar == ToolbarPlace.TOP
            val scope = rememberCoroutineScope()
            // How much of the sliding sidebar is in view, 0–1.
            val drawer = remember { Animatable(0f) }
            val drawerSeen by remember { derivedStateOf { drawer.value > 0f } }
            val sidebarWidth = layout.sidebarWidth
            val widthPx = with(LocalDensity.current) { sidebarWidth.toPx() }

            fun slide(open: Boolean) {
                scope.launch { drawer.animateTo(if (open) 1f else 0f, spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow)) }
            }

            fun pull(by: Float) {
                scope.launch { drawer.snapTo(edge.pulled(drawer.value, by, widthPx)) }
            }

            fun release(
                speed: Float,
                enough: Float = 0.5f,
            ) {
                // Only once it is where it was last pulled to.
                scope.launch { slide(edge.opens(drawer.value, speed, enough)) }
            }
            val slider = Modifier.draggable(rememberDraggableState(::pull), Orientation.Horizontal, onDragStopped = { release(it) })
            // The swipe over a page that begins it already tells what it is for.
            val overPage = if (docked || fullscreen || !browser.settings.sidebarOverPage) null else SidebarPull(edge, ::pull) { release(it, enough = 0.15f) }
            // The same way back, from anywhere on the sidebar that has no use for the swipe itself.
            val pushed: (Float) -> Unit = { release(it, enough = 0.85f) }
            val push = remember(edge, widthPx) { SidebarPush(SidebarPull(edge, ::pull, pushed)) }
            val back = Modifier.nestedScroll(push).draggable(rememberDraggableState(::pull), Orientation.Horizontal, onDragStopped = { pushed(it) })

            // Unfolded with the sidebar out: folded again, it shouldn't be in the way.
            LaunchedEffect(docked) { if (docked) drawer.snapTo(0f) }
            // What another app opened shouldn't be left under something else.
            LaunchedEffect(browser.arrivals) {
                if (browser.arrivals == 0) return@LaunchedEffect
                ui.address = null
                ui.sheet = null
                drawer.snapTo(0f)
            }
            // A hidden toolbar is over the page now.
            var toolbarOut by remember { mutableStateOf(false) }
            val toolbarStays = layout.toolbar == ToolbarPlace.HIDDEN && ui.address == null && ui.sheet == null && !drawerSeen && !fullscreen
            LaunchedEffect(toolbarStays, browser.arrivals) { toolbarOut = false }
            // The settings are opened from the sidebar, but lead back to the page.
            LaunchedEffect(inSettings) { if (inSettings) drawer.animateTo(0f) }

            val direction = LocalLayoutDirection.current
            val bars = WindowInsets.systemBars.union(WindowInsets.displayCutout).asPaddingValues()
            // The page makes room for its keyboard at once instead of being laid out anew on every frame.
            val ownKeyboard = ui.address == null && ui.sheet == null
            val keyboard = if (ownKeyboard) WindowInsets.imeAnimationTarget.asPaddingValues().calculateBottomPadding() else 0.dp
            val top = bars.calculateTopPadding()
            val start = bars.calculateStartPadding(direction)
            val end = bars.calculateEndPadding(direction)
            val bottom = bars.calculateBottomPadding()
            // Between the page and the edges of the screen, or the toolbar.
            val above = top + layout.above
            val below = bottom + layout.below
            val margin = layout.margin
            val pageArea =
                if (fullscreen) {
                    Modifier
                } else {
                    Modifier.padding(
                        start = start + if (docked && edge == SidebarEdge.LEFT) sidebarWidth else margin,
                        top = above,
                        end = end + if (docked && edge == SidebarEdge.RIGHT) sidebarWidth else margin,
                        bottom = maxOf(keyboard, below),
                    )
                }

            // A page that wants the whole screen is alone there; the others come back after it.
            val split = if (fullscreen) null else state.splitOf(page?.tabId)
            val panes = remember(split, maxWidth, maxHeight) { PaneLayout(split, maxWidth, maxHeight) }
            val cover = if (systemDark) Color(0xFF1C1B1A) else Color.White
            if (page != null) Panes(browser, if (fullscreen) listOf(page) else browser.panes, panes, cover, overPage, Modifier.fillMaxSize().then(pageArea))
            if (!fullscreen) {
                Frame(paints, pager, panes.takeIf { page != null }, cover, pageArea)
                if (page == null) {
                    EmptySpace(state.currentSpace, Modifier.fillMaxSize().then(if (overPage == null) Modifier else slider).then(pageArea)) { ui.address = AddressMode.NewTab }
                } else {
                    PaneControls(browser, ui, panes, docked, Modifier.fillMaxSize().then(pageArea))
                }
                val shared = if (layout.toolbarAcross) 0.dp else sidebarWidth
                val along =
                    Modifier
                        .align(if (layout.toolbar == ToolbarPlace.BOTTOM) Alignment.BottomCenter else Alignment.TopCenter)
                        .padding(
                            start = start + if (edge == SidebarEdge.LEFT) shared else 0.dp,
                            top = top,
                            end = end + if (edge == SidebarEdge.RIGHT) shared else 0.dp,
                            bottom = bottom,
                        )
                val sliding = along.then(if (docked) Modifier else slider)
                val onSidebar: () -> Unit = { if (docked) browser.settings.sidebarDocked = false else slide(true) }
                when (layout.toolbar) {
                    ToolbarPlace.NONE -> Unit
                    ToolbarPlace.BOTTOM, ToolbarPlace.TOP -> Toolbar(browser, ui, edge, sliding, onSidebar)
                    ToolbarPlace.ABOVE_PAGE -> PageToolbar(browser, ui, edge, docked, sliding, onSidebar)
                    ToolbarPlace.HIDDEN -> {
                        ToolbarStrip(sliding) { toolbarOut = true }
                        // It leaves as soon as the sidebar is in view, so that can't be pulled out by it.
                        ToolbarOverPage(toolbarOut, paints, pager, { toolbarOut = false }) { place -> PageToolbar(browser, ui, edge, docked, along.then(place), onSidebar) }
                    }
                }
                if (drawerSeen && !docked) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .drawBehind { drawRect(Color.Black, alpha = 0.45f * drawer.value) }
                            .then(slider)
                            .clickable(null, null, onClickLabel = tr("Close sidebar", "Uždaryti šoninę juostą")) { slide(false) },
                    )
                }
                val place =
                    if (docked) {
                        Modifier
                    } else {
                        Modifier
                            .graphicsLayer { translationX = edge.shift(drawer.value, size.width) }
                            .clip(if (edge == SidebarEdge.LEFT) RoundedCornerShape(topEnd = 22.dp, bottomEnd = 22.dp) else RoundedCornerShape(topStart = 22.dp, bottomStart = 22.dp))
                            .drawBehind { drawSpaces(drawerPaints, pager) }
                            // Out of sight it is out of reach of screen readers too.
                            .then(if (drawerSeen) Modifier else Modifier.clearAndSetSemantics {})
                            .then(back)
                    }
                // It reaches the very edge of the screen, but nothing in it is under a cutout or a bar.
                val upper = if (docked && layout.toolbarAcross) top + TOOLBAR else top
                val inset = if (edge == SidebarEdge.LEFT) PaddingValues(start = start, top = upper, bottom = bottom) else PaddingValues(top = upper, end = end, bottom = bottom)
                val sidebar =
                    Modifier
                        .align(if (edge == SidebarEdge.LEFT) Alignment.CenterStart else Alignment.CenterEnd)
                        .fillMaxHeight()
                        .width(sidebarWidth + if (edge == SidebarEdge.LEFT) start else end)
                        .then(place)
                        .padding(inset)
                val onToggle: () -> Unit = { if (wide) browser.settings.sidebarDocked = !docked else slide(false) }
                val onPicked = {
                    toolbarOut = false
                    if (!docked) slide(false)
                }
                if (layout.sidebar == Layout.COLLAPSED) {
                    CollapsedSidebar(browser, ui, pager, paints, docked, onToggle, onPicked, sidebar)
                } else {
                    Sidebar(browser, ui, pager, paints, edge, layout.sidebar == Layout.SINGLE, docked, onToggle, onPicked, sidebar)
                }
            }

            // The last enabled one goes first.
            val returning = browser.returning
            // The tab may have closed itself just now: another one shouldn't go in its place.
            val activity = LocalActivity.current
            BackHandler(returning != null) {
                if (returning == null || returning != browser.returning) return@BackHandler
                val fromOutside = browser.isFromOutside(returning)
                browser.goBackFrom(returning)
                if (fromOutside) activity?.moveTaskToBack(true)
            }
            BackHandler(page?.canGoBack == true) { page?.goBack() }
            BackHandler(toolbarOut) { toolbarOut = false }
            BackHandler(!docked && drawerSeen) { slide(false) }
            BackHandler(fullscreen) { page?.exitFullscreen() }
            Glance(browser, paint, cover, small, pageArea) { ui.sheet = Sheet.Site(it) }

            // In the middle of the page, not of the screen.
            val aside =
                when {
                    !docked -> PaddingValues()
                    edge == SidebarEdge.LEFT -> PaddingValues(start = start + sidebarWidth)
                    else -> PaddingValues(end = end + sidebarWidth)
                }
            val translation = (over ?: page)?.translation
            if (translation?.isOpen == true && browser.settings.engine.translate && ownKeyboard && !drawerSeen && !fullscreen && over?.fullscreen != true && browser.pages.loginQuestion == null) {
                TranslationCard(
                    translation,
                    browser.settings.engine,
                    Modifier.align(Alignment.BottomCenter).padding(aside).padding(start = 8.dp, top = top, end = 8.dp, bottom = maxOf(keyboard, below) + 8.dp).widthIn(max = 480.dp).fillMaxWidth(),
                ) { ui.sheet = Sheet.Settings(SettingsPane.LANGUAGE) }
            }
            Notice(browser, Modifier.align(Alignment.BottomCenter).padding(aside).padding(bottom = below + 12.dp))

            if ((fullscreen || over?.fullscreen == true) && !small) FullscreenNote(Modifier.align(Alignment.TopCenter).padding(top = top + 24.dp))

            val address = ui.address
            if (address != null) {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)).clickable(null, null, onClickLabel = tr("Close", "Uždaryti")) { ui.address = null })
                BackHandler { ui.address = null }
                Omnibox(
                    browser,
                    address,
                    when {
                        wide -> Modifier.align(Alignment.TopCenter).imePadding().padding(top = top + if (low) 8.dp else 96.dp).widthIn(max = 560.dp).fillMaxWidth(0.8f)
                        toolbarOnTop -> Modifier.align(Alignment.TopCenter).imePadding().padding(start = 8.dp, top = top + 4.dp, end = 8.dp, bottom = 8.dp).fillMaxWidth()
                        else -> Modifier.align(Alignment.BottomCenter).imePadding().padding(start = 8.dp, top = top, end = 8.dp, bottom = 8.dp).fillMaxWidth()
                    },
                ) {
                    ui.address = null
                    if (!docked) slide(false)
                }
            }
            Sheets(browser, ui, systemDark)
            if (ui.address == null && ui.sheet == null && !drawerSeen) {
                LoginChoice(browser.pages, Modifier.align(Alignment.BottomCenter).padding(aside).imePadding().padding(start = 8.dp, top = top, end = 8.dp, bottom = 8.dp).widthIn(max = 480.dp).fillMaxWidth())
            }
        }
        AnimatedVisibility(inSettings, enter = fadeIn(tween(150)), exit = fadeOut(tween(150))) {
            SettingsScreen(browser, inSettings, (ui.sheet as? Sheet.Settings)?.start) { ui.sheet = null }
        }
        ExtensionWindow(browser.pages.extensions)
        // Nothing a page asks may come between the user and what an extension is to be allowed.
        if (browser.pages.extensions.question == null) PagePrompts(browser.pages)
        ExtensionQuestions(browser.pages.extensions)
        DefaultBrowserQuestion(browser)
    }
}

@Composable
private fun spacePaints(
    spaces: List<Space>,
    systemDark: Boolean,
): List<ChromePaint> = spaces.map { remember(it.theme, systemDark) { chromePaint(it.theme, systemDark) } }

/** Keeps the swiped page and the current workspace the same. */
@Composable
private fun FollowSpace(
    browser: Browser,
    pager: PagerState,
) {
    val index = browser.state.spaces.indexOf(browser.state.currentSpace)
    // The scroll we started ourselves, if any: pages it passes aren't the user's choice.
    val ours = remember { arrayOfNulls<Any>(1) }
    LaunchedEffect(index) {
        if (pager.currentPage == index && !pager.isScrollInProgress) return@LaunchedEffect
        val scroll = Any()
        ours[0] = scroll
        try {
            pager.animateScrollToPage(index, animationSpec = spring(stiffness = Spring.StiffnessMediumLow))
        } finally {
            if (ours[0] === scroll) ours[0] = null
        }
    }
    LaunchedEffect(pager) {
        // Null while moving, so that coming back to the same page counts too.
        snapshotFlow { if (pager.isScrollInProgress) null else pager.currentPage }.collect { settled ->
            val space = settled?.let(browser.state.spaces::getOrNull)
            if (ours[0] == null && space != null) browser.update { selectSpace(space.id) }
        }
    }
}

/** The backgrounds of the workspaces: while swiping, one fades into the other. */
private fun DrawScope.drawSpaces(
    paints: List<ChromePaint>,
    pager: PagerState,
) {
    val at = (pager.currentPage + pager.currentPageOffsetFraction).coerceIn(0f, paints.lastIndex.toFloat())
    val first = at.toInt()
    drawChrome(paints[first])
    if (at - first > 0.001f) drawChrome(paints[first + 1], at - first)
}

/** The background. Pages are surfaces behind this window, so a round-cornered hole is left for each of the [panes]; the [modifier] is that of their area. */
@Composable
private fun Frame(
    paints: List<ChromePaint>,
    pager: PagerState,
    panes: PaneLayout?,
    cover: Color,
    modifier: Modifier,
) {
    var area by remember { mutableStateOf(Rect.Zero) }
    Box(
        Modifier.fillMaxSize().drawWithCache {
            val corner = CornerRadius(PANE_CORNER.toPx())
            val path = Path()
            // Where a border was dragged away from a page: there is nothing behind the window yet, or the page next to it.
            val bare = Path()
            panes?.holes(area, PANE_GAP.roundToPx()).orEmpty().forEach { hole ->
                val seen = Path().apply { addRoundRect(RoundRect(hole.seen, corner)) }
                path.addPath(seen)
                if (hole.seen != hole.page) bare.addPath(Path.combine(PathOperation.Difference, seen, Path().apply { addRect(hole.page) }))
            }
            onDrawBehind {
                clipPath(path, ClipOp.Difference) { drawSpaces(paints, pager) }
                drawPath(bare, cover)
            }
        },
    ) {
        Box(modifier.onPlaced { area = it.boundsInParent() }.fillMaxSize())
    }
}

@Composable
private fun Toolbar(
    browser: Browser,
    ui: ScreenUi,
    edge: SidebarEdge,
    modifier: Modifier,
    onSidebar: () -> Unit,
) {
    Row(modifier.fillMaxWidth().height(TOOLBAR).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        // Its button is on the side the sidebar comes from.
        if (edge == SidebarEdge.LEFT) SidebarButton(onSidebar) else NewTabButton(ui)
        AddressPill(browser, ui, Modifier.weight(1f).padding(horizontal = 4.dp)) { ui.address = AddressMode.Current }
        ReloadButton(browser.page)
        if (edge == SidebarEdge.LEFT) NewTabButton(ui) else SidebarButton(onSidebar)
    }
}

/**
 * A hidden toolbar over the page, on the background that would be there without the page. A touch
 * anywhere else puts it away. The [toolbar] gets what it needs besides its place.
 */
@Composable
private fun ToolbarOverPage(
    open: Boolean,
    paints: List<ChromePaint>,
    pager: PagerState,
    onClose: () -> Unit,
    toolbar: @Composable BoxScope.(Modifier) -> Unit,
) {
    if (open) Box(Modifier.fillMaxSize().clickable(null, null, onClickLabel = tr("Hide address bar", "Slėpti adreso juostą"), onClick = onClose))
    val height = with(LocalDensity.current) { TOOLBAR.roundToPx() }
    AnimatedVisibility(open, Modifier.fillMaxSize(), slideInVertically(tween(200)) { -height } + fadeIn(tween(200)), slideOutVertically(tween(150)) { -height } + fadeOut(tween(150))) {
        val line = LocalChrome.current.line
        var area by remember { mutableStateOf(Rect.Zero) }
        Box(
            Modifier.fillMaxSize().drawBehind {
                clipRect(area.left, 0f, area.right, area.bottom) { drawSpaces(paints, pager) }
                drawRect(line, area.bottomLeft - Offset(0f, 1.dp.toPx()), Size(area.width, 1.dp.toPx()))
            },
        ) {
            // Between its buttons a touch is still the toolbar's.
            toolbar(Modifier.onPlaced { area = it.boundsInParent() }.pointerInput(Unit) {})
        }
    }
}

@Composable
internal fun SidebarButton(onClick: () -> Unit) = IconButton(Icons.Sidebar, tr("Sidebar", "Šoninė juosta"), onClick = onClick)

@Composable
internal fun NewTabButton(ui: ScreenUi) = IconButton(Icons.Plus, tr("New tab", "Naujas skirtukas")) { ui.address = AddressMode.NewTab }

@Composable
private fun EmptySpace(
    space: Space,
    modifier: Modifier,
    onNewTab: () -> Unit,
) {
    val colors = LocalChrome.current
    Box(modifier, contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            SpaceIcon(space.icon, colors.text, 48.dp)
            Spacer(Modifier.height(12.dp))
            Text(space.name, color = colors.text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(20.dp))
            Text(
                tr("New tab", "Naujas skirtukas"),
                Modifier.clip(RowShape).background(colors.element).clickable(onClick = onNewTab).padding(horizontal = 20.dp, vertical = 13.dp),
                color = colors.text,
                fontSize = 15.sp,
            )
        }
    }
}

@Composable
private fun Notice(
    browser: Browser,
    modifier: Modifier,
) {
    val message = browser.message
    val context = LocalContext.current
    LaunchedEffect(message) {
        if (message != null) {
            delay(if (message.icon == null) 6_000 else 3_000)
            browser.dismissMessage(message)
        }
    }
    // Keeps the text while the note fades out.
    var last by remember { mutableStateOf(Message("")) }
    if (message != null) SideEffect { last = message }
    AnimatedVisibility(message != null, modifier, fadeIn(tween(150)) + scaleIn(initialScale = 0.95f), fadeOut(tween(150)) + scaleOut(targetScale = 0.95f)) {
        val shown = message ?: last
        val colors = LocalChrome.current
        Row(
            Modifier.background(colors.popup, TileShape).padding(start = 16.dp, end = if (shown.undo || shown.file != null) 4.dp else 16.dp).height(48.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            shown.icon?.let {
                Icon(it, null, Modifier.size(20.dp), tint = colors.onPopup)
                Spacer(Modifier.width(10.dp))
            }
            Text(shown.text, Modifier.widthIn(max = 240.dp), color = colors.onPopup, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (shown.undo) TextButton(browser::undoRemoval) { Text(tr("Undo", "Atšaukti")) }
            shown.file?.let { file ->
                TextButton({
                    browser.dismissMessage(shown)
                    openDownload(context, browser, file)
                }) { Text(tr("Open", "Atidaryti")) }
            }
        }
    }
}

/** A page without the frame around it could pretend to be anything, so for a while this is over it. */
@Composable
private fun FullscreenNote(modifier: Modifier) {
    val colors = LocalChrome.current
    var shown by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        delay(5_000)
        shown = false
    }
    AnimatedVisibility(shown, modifier, exit = fadeOut(tween(300))) {
        Text(tr("Full screen. Exit with the Back button.", "Visas ekranas. Išeisi mygtuku „Atgal“."), Modifier.background(colors.popup, TileShape).padding(horizontal = 16.dp, vertical = 14.dp), color = colors.onPopup, fontSize = 14.sp)
    }
}

@Composable
private fun SystemBars(
    dark: Boolean,
    hidden: Boolean,
) {
    val window = LocalActivity.current?.window ?: return
    // Folded or turned, the activity takes its own bar colours again, see enableEdgeToEdge.
    LaunchedEffect(window, dark, hidden, LocalConfiguration.current) {
        WindowCompat.getInsetsController(window, window.decorView).run {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (hidden) hide(WindowInsetsCompat.Type.systemBars()) else show(WindowInsetsCompat.Type.systemBars())
        }
    }
}
