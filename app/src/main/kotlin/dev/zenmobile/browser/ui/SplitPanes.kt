package dev.zenmobile.browser.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toOffset
import androidx.compose.ui.unit.toRect
import dev.zenmobile.browser.Browser
import dev.zenmobile.browser.model.Gap
import dev.zenmobile.browser.model.Grid
import dev.zenmobile.browser.model.Side
import dev.zenmobile.browser.model.Split
import dev.zenmobile.browser.model.editSplit
import dev.zenmobile.browser.model.hasRoomBeside
import dev.zenmobile.browser.model.selectTab
import dev.zenmobile.browser.model.takeOut
import dev.zenmobile.browser.model.unsplit
import dev.zenmobile.browser.pages.Page
import dev.zenmobile.browser.tr
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.roundToInt

/** Between two panes, as in Zen. */
internal val PANE_GAP = 8.dp
internal val PANE_CORNER = 12.dp

/** How thick a border is for a finger. */
private val GRAB = 24.dp
private val HANDLE_WIDTH = 48.dp
private val HANDLE_HEIGHT = 24.dp

/** A dragged border that rests for this long gives the pages their new sizes. */
private const val REST_MS = 120L

// How a split fits the screen

/** Which way the outermost panes have to lie on a screen: next to each other or not; null when both ways are fine. */
private fun forcedAcross(
    width: Dp,
    height: Dp,
): Boolean? =
    when {
        width < 600.dp && height > width -> false
        height < 500.dp -> true
        else -> null
    }

/** The split as a screen of this size shows it: on its side when its panes would be too narrow or too low. */
internal fun shownAs(
    split: Split,
    width: Dp,
    height: Dp,
): Split = if ((forcedAcross(width, height) ?: split.layout.across) == split.layout.across) split else split.turned()

/** Where the panes are in a space, by tab id. The [gap] is taken only from the edges inside. */
internal fun Split.places(
    space: IntSize,
    gap: Int,
): Map<String, IntRect> =
    areas().mapValues { (_, area) ->
        fun start(
            at: Float,
            length: Int,
        ) = if (at <= 0f) 0 else (at * length).roundToInt() + gap - gap / 2

        fun end(
            at: Float,
            length: Int,
        ) = if (at >= 1f) length else (at * length).roundToInt() - gap / 2
        val left = start(area.left, space.width)
        val top = start(area.top, space.height)
        // Over a keyboard there may be less room than the gaps take.
        IntRect(left, top, maxOf(left, end(area.right, space.width)), maxOf(top, end(area.bottom, space.height)))
    }

/** The strip along a border, [thick] pixels wide. */
internal fun Gap.place(
    space: IntSize,
    thick: Int,
): IntRect {
    val left = (area.left * space.width).roundToInt()
    val top = (area.top * space.height).roundToInt()
    return if (across) {
        IntRect(left - thick / 2, top, left - thick / 2 + thick, (area.bottom * space.height).roundToInt())
    } else {
        IntRect(left, top - thick / 2, (area.right * space.width).roundToInt(), top - thick / 2 + thick)
    }
}

/** Without a side it is the whole of it. */
internal fun Rect.half(side: Side?): Rect =
    when (side) {
        Side.LEFT -> copy(right = center.x)
        Side.TOP -> copy(bottom = center.y)
        Side.RIGHT -> copy(left = center.x)
        Side.BOTTOM -> copy(top = center.y)
        null -> this
    }

/**
 * Which view shows which tab, by the view's number: a tab that stays keeps its view, a new one gets
 * the view of one that left. So another tab needs no new view, and another layout changes none.
 */
internal fun views(
    old: List<String?>,
    tabs: List<String>,
): List<String?> {
    val new = (tabs - old.toSet()).toMutableList()
    val kept = old.map { id -> if (id in tabs) id else new.removeFirstOrNull() }
    return (kept + new).dropLastWhile { it == null }
}

/** A tab carried by its handle. */
internal data class Moving(
    val tabId: String,
    /** The tab it would go beside or, without a [half], in place of; null when nothing would change there. */
    val over: String? = null,
    /** Which half of that tab's pane it would get, as it is seen. */
    val half: Side? = null,
    /** What the split in the state becomes then. */
    val after: Split? = null,
)

/** Where a page is [seen] through the window, and where the [page] itself is behind it. */
internal data class Hole(
    val seen: Rect,
    val page: Rect,
)

/**
 * The panes on a screen of a certain size, and what a finger is doing with them. The [state] is the
 * split as it is kept; without one a single page has all the space.
 */
@Stable
internal class PaneLayout(
    private val state: Split?,
    private val width: Dp,
    private val height: Dp,
) {
    /** As it is shown. */
    val split: Split? = state?.let { shownAs(it, width, height) }

    /** The split is shown on its side. */
    val turned: Boolean = split !== state

    /** With a dragged border where the finger is. */
    var seen by mutableStateOf(split)

    /**
     * With the sizes the pages have. The main thread waits for Gecko to set up a page's surface anew for
     * every new size, so the pages don't follow a dragged border on every frame: until it rests,
     * it goes over them like the edge of a curtain.
     */
    var laid by mutableStateOf(split)

    /** The border under the finger. */
    var pulled by mutableStateOf<Gap?>(null)
    var moving by mutableStateOf<Moving?>(null)

    /** What a side that is seen is in the state. */
    fun inState(side: Side): Side = if (turned) side.turned() else side

    /** Where something at a [side] of all the pages ends up being seen: on a narrow screen it can only be above or below. */
    fun fitting(side: Side): Side = if ((forcedAcross(width, height) ?: side.across) == side.across) side else side.turned()

    /** Where a tab carried to a [point] would go; the [places] are those of [split]. */
    fun carried(
        tabId: String,
        point: Offset,
        places: Map<String, IntRect>,
    ): Moving {
        val nowhere = Moving(tabId)
        if (state == null || split == null) return nowhere
        val (over, place) = places.entries.firstOrNull { (id, pane) -> id != tabId && pane.toRect().contains(point) } ?: return nowhere
        val at = Side.at((point.x - place.left) / place.width, (point.y - place.top) / place.height)
        // Two can't lie the other way here; in the state they would, and only the computer would show it.
        val side = if (at != null && split.tabs.size == 2) fitting(at) else at
        val after = state.moving(tabId, over, side?.let(::inState))
        val shown = shownAs(after, width, height)
        if (shown == split) return nowhere
        // With another outermost line the screen may turn everything.
        return Moving(tabId, over, if (shown == split.moving(tabId, over, side)) side else side?.turned(), after)
    }

    /** The split in the state laid out the other way, as Zen's toggle does it; null when that wouldn't be seen here. */
    fun toggled(): Split? {
        val other = state?.laidOut(if (state.layout.across) Grid.COLUMN else Grid.ROW) ?: return null
        return other.takeIf { shownAs(it, width, height).borders() != split?.borders() }
    }

    /** How the panes lie, whatever their sizes. */
    private fun Split.borders() = gaps().map { it.path to it.across }

    /** The holes the window needs when the pages have this [area] of it. */
    fun holes(
        area: Rect,
        gap: Int,
    ): List<Hole> {
        val space = IntSize(area.width.roundToInt(), area.height.roundToInt())
        val pages = laid?.places(space, gap) ?: return listOf(Hole(area, area))
        return seen?.places(space, gap).orEmpty().map { (id, place) -> Hole(place.toRect().translate(area.topLeft), pages.getValue(id).toRect().translate(area.topLeft)) }
    }
}

// Words for sides

/** Where something is. */
internal val Side.place: String
    get() =
        when (this) {
            Side.LEFT -> tr("on the left", "kairėje")
            Side.TOP -> tr("at the top", "viršuje")
            Side.RIGHT -> tr("on the right", "dešinėje")
            Side.BOTTOM -> tr("at the bottom", "apačioje")
        }

/** Where something goes. */
internal val Side.way: String
    get() =
        when (this) {
            Side.LEFT -> tr("left", "kairėn")
            Side.TOP -> tr("up", "aukštyn")
            Side.RIGHT -> tr("right", "dešinėn")
            Side.BOTTOM -> tr("down", "žemyn")
        }

private val Side.arrow: ImageVector
    get() =
        when (this) {
            Side.LEFT -> Icons.Back
            Side.TOP -> Icons.Up
            Side.RIGHT -> Icons.Forward
            Side.BOTTOM -> Icons.Down
        }

// On screen

/** Gives the content a place in all the space there is, whichever way the text goes. */
private fun Modifier.placedAt(place: Density.(space: IntSize) -> IntRect): Modifier =
    layout { measurable, constraints ->
        val space = IntSize(constraints.maxWidth, constraints.maxHeight)
        val at = place(space)
        val content = measurable.measure(Constraints.fixed(at.width, at.height))
        layout(space.width, space.height) { content.place(at.topLeft) }
    }

/** The pages, each in its pane. */
@Composable
internal fun Panes(
    browser: Browser,
    pages: List<Page>,
    layout: PaneLayout,
    cover: Color,
    pull: SidebarPull?,
    modifier: Modifier = Modifier,
) {
    val last = remember { arrayOf(emptyList<String?>()) }
    val views = views(last[0], pages.map { it.tabId })
    last[0] = views
    LaunchedEffect(layout) {
        snapshotFlow { layout.seen }.collectLatest { seen ->
            delay(REST_MS)
            layout.laid = seen
        }
    }
    Box(modifier) {
        // Nothing but the key may be in the loop, or a view would be made anew when one before it goes.
        views.withIndex().filter { it.value != null }.forEach { (view, tabId) ->
            key(view) {
                val page = pages.first { it.tabId == tabId }
                PageView(page, Modifier.placedAt { space -> layout.laid?.places(space, PANE_GAP.roundToPx())?.get(tabId) ?: IntRect(0, 0, space.width, space.height) }, cover, pull = pull) {
                    if (page !== browser.page && page in browser.panes) browser.update { selectTab(page.tabId) }
                }
            }
        }
    }
}

/**
 * What is over the pages: the outline of the one in use, borders and handles, and the mark where something dragged would land.
 * Under a sidebar that slides over the pages they are not [reachable] for what is dragged in it.
 */
@Composable
internal fun PaneControls(
    browser: Browser,
    ui: ScreenUi,
    layout: PaneLayout,
    reachable: Boolean,
    modifier: Modifier = Modifier,
) {
    val accent = MaterialTheme.colorScheme.primary
    val active = browser.page?.tabId
    var bounds by remember { mutableStateOf<Rect?>(null) }
    val area = bounds.takeIf { reachable }
    SideEffect {
        ui.drop.turned = layout.turned
        ui.drop.area = area
    }
    DisposableEffect(ui) { onDispose { ui.drop.area = null } }
    BoxWithConstraints(modifier.onGloballyPositioned { bounds = it.boundsInRoot() }) {
        val space = IntSize(constraints.maxWidth, constraints.maxHeight)
        Canvas(Modifier.fillMaxSize()) {
            val places = layout.seen?.places(space, PANE_GAP.roundToPx()).orEmpty().mapValues { it.value.toRect() }
            places[active]?.let { drawOutline(accent, it) }
            layout.pulled?.let { pulled ->
                val now = layout.seen?.gaps()?.firstOrNull { it.path == pulled.path && it.index == pulled.index }
                if (now != null) drawGrip(accent, now.place(space, 4.dp.roundToPx()).toRect(), now.across)
            }
            layout.moving?.let { moving ->
                places[moving.tabId]?.let { drawRoundRect(Color.Black, it.topLeft, it.size, CornerRadius(PANE_CORNER.toPx()), alpha = 0.3f) }
                places[moving.over]?.let { drawMark(accent, it, moving.half) }
            }
            ui.drop.over?.let { drawMark(accent, size.toRect(), it.side?.let(layout::fitting)) }
        }
        val split = layout.split
        if (split != null) {
            split.gaps().forEach { gap -> key(gap.path, gap.index) { Border(browser, layout, split, gap, space) } }
            // Above the borders, which reach into the panes.
            split.tabs.forEach { tabId -> key(tabId) { PaneHandle(browser, ui, layout, split, tabId, space) } }
        }
    }
}

/** Around the pane, so that nothing of the page is under it. */
private fun DrawScope.drawOutline(
    color: Color,
    pane: Rect,
) {
    val width = 2.dp.toPx()
    val line = pane.inflate(width / 2)
    drawRoundRect(color, line.topLeft, line.size, CornerRadius(PANE_CORNER.toPx() + width / 2), Stroke(width))
}

private fun DrawScope.drawGrip(
    color: Color,
    border: Rect,
    across: Boolean,
) {
    val length = 40.dp.toPx()
    val grip = if (across) Size(border.width, minOf(length, border.height)) else Size(minOf(length, border.width), border.height)
    drawRoundRect(color, border.center - Offset(grip.width / 2, grip.height / 2), grip, CornerRadius(grip.minDimension / 2))
}

private fun DrawScope.drawMark(
    color: Color,
    place: Rect,
    side: Side?,
) {
    val at = place.half(side)
    val corner = CornerRadius(PANE_CORNER.toPx())
    drawRoundRect(color, at.topLeft, at.size, corner, alpha = if (side == null) 0.2f else 0.35f)
    val line = at.deflate(1.dp.toPx())
    drawRoundRect(color, line.topLeft, line.size, corner, Stroke(2.dp.toPx()))
}

/** A border to drag. For the finger it stays where it was, and only what is seen goes along. */
@Composable
private fun Border(
    browser: Browser,
    layout: PaneLayout,
    split: Split,
    gap: Gap,
    space: IntSize,
) {
    val length = gap.span * if (gap.across) space.width else space.height
    Box(
        Modifier.placedAt { gap.place(it, GRAB.roundToPx()) }.pointerInput(layout, gap, length) {
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                var by = 0f
                var done = false
                layout.pulled = gap
                try {
                    done =
                        drag(down.id) { change ->
                            val way = change.position - down.position
                            by = (if (gap.across) way.x else way.y) * 100 / length
                            layout.seen = split.resizing(gap, by)
                            change.consume()
                        }
                } finally {
                    layout.pulled = null
                    if (!done) layout.seen = split
                }
                // The way to the border is the same in a split that is turned.
                if (done) browser.update { editSplit(split.id) { it.resizing(gap, by) } }
            }
        },
    )
}

/** Zen's dots at the top of a pane: a tap opens the pane's menu, dragged they carry it elsewhere. */
@Composable
private fun PaneHandle(
    browser: Browser,
    ui: ScreenUi,
    layout: PaneLayout,
    split: Split,
    tabId: String,
    space: IntSize,
) {
    val colors = LocalChrome.current
    val name = browser.state.tabs[tabId]?.name.orEmpty()
    var menu by remember { mutableStateOf(false) }

    fun Density.handleIn(places: Map<String, IntRect>): IntRect {
        val pane = places.getValue(tabId)
        val width = HANDLE_WIDTH.roundToPx()
        val left = pane.center.x - width / 2
        return IntRect(left, pane.top, left + width, pane.top + HANDLE_HEIGHT.roundToPx())
    }
    Box(
        Modifier
            .placedAt { handleIn((layout.seen ?: split).places(it, PANE_GAP.roundToPx())) }
            .pointerInput(layout, space) {
                val places = split.places(space, PANE_GAP.roundToPx())
                val corner = handleIn(places).topLeft.toOffset()
                try {
                    detectDragGestures(
                        onDragEnd = {
                            val after = layout.moving?.after
                            layout.moving = null
                            if (after != null) browser.update { editSplit(after.id) { after } }
                        },
                        onDragCancel = { layout.moving = null },
                    ) { change, _ ->
                        change.consume()
                        layout.moving = layout.carried(tabId, corner + change.position, places)
                    }
                } finally {
                    layout.moving = null
                }
            }.clickable(null, null, role = Role.Button) { menu = true }
            .semantics { contentDescription = tr("Pane menu: $name", "Skydelio meniu: $name") }
            .drawBehind {
                val pill = Size(34.dp.toPx(), 12.dp.toPx())
                val at = Offset((size.width - pill.width) / 2, 4.dp.toPx())
                val corner = CornerRadius(pill.height / 2)
                drawRoundRect(colors.popup, at, pill, corner, alpha = 0.92f)
                drawRoundRect(colors.onPopup, at, pill, corner, Stroke(1.dp.toPx()), alpha = 0.2f)
                for (dot in -1..1) drawCircle(colors.onPopup, 1.5.dp.toPx(), Offset(size.width / 2 + dot * 6.dp.toPx(), at.y + pill.height / 2), alpha = 0.75f)
            },
    ) {
        PaneMenu(browser, ui, layout, split, tabId, menu) { menu = false }
    }
}

@Composable
private fun PaneMenu(
    browser: Browser,
    ui: ScreenUi,
    layout: PaneLayout,
    split: Split,
    tabId: String,
    expanded: Boolean,
    onDismiss: () -> Unit,
) {
    fun act(action: () -> Unit) {
        onDismiss()
        action()
    }
    DropdownMenu(expanded, onDismiss) {
        Entry(tr("Remove from Split View", "Atskirti"), Icons.Expand) { act { browser.update { takeOut(tabId).selectTab(tabId) } } }
        Entry(tr("Close", "Uždaryti"), Icons.Close) { act { browser.close(tabId) } }
        HorizontalDivider()
        val sides = if (split.lineOf(tabId)?.across == true) listOf(Side.LEFT, Side.RIGHT) else listOf(Side.TOP, Side.BOTTOM)
        if (browser.state.hasRoomBeside(tabId)) {
            sides.forEach { side -> Entry(tr("Add ${side.place}", "Pridėti ${side.place}"), Icons.Plus) { act { ui.address = AddressMode.Beside(tabId, layout.inState(side)) } } }
        }
        sides.forEach { side ->
            val by = if (side.before) -1 else 1
            if (split.shifting(tabId, by) != split) Entry(tr("Move ${side.way}", "Perkelti ${side.way}"), side.arrow) { act { browser.update { editSplit(split.id) { it.shifting(tabId, by) } } } }
        }
        layout.toggled()?.let { other -> Entry(tr("Change direction", "Keisti kryptį"), Icons.Turn) { act { browser.update { editSplit(other.id) { other } } } } }
        Entry(tr("Unsplit tabs", "Išardyti Split View"), Icons.Unfold) { act { browser.update { unsplit(split.id) } } }
    }
}
