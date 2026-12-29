package dev.zenmobile.browser.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.LocalPinnableContainer
import androidx.compose.ui.layout.PinnableContainer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.unit.sp
import dev.zenmobile.browser.Browser
import dev.zenmobile.browser.model.Place
import dev.zenmobile.browser.model.Position
import dev.zenmobile.browser.model.canSplit
import dev.zenmobile.browser.model.move
import dev.zenmobile.browser.model.onScreen
import dev.zenmobile.browser.tr

/**
 * Dragging tabs, folders and splits around the sidebar, and tabs onto the [pages]. Coordinates are
 * those of the whole window. In a narrow sidebar the Essentials are [stacked] one under another.
 */
class SidebarDrag(
    private val browser: Browser,
    private val pages: PageDrop,
    internal val stacked: Boolean = false,
) {
    class Target(
        val zone: DropZone,
        val edge: DropEdge,
        val bounds: Rect,
        val position: Position,
    )

    /** The item being dragged. */
    var item by mutableStateOf<String?>(null)
        private set
    var pointer by mutableStateOf(Offset.Zero)
        private set
    var target by mutableStateOf<Target?>(null)
        private set

    private class Area(
        val owner: Any,
        val bounds: Rect,
    )

    private val zones = HashMap<DropZone, Area>()

    fun place(
        zone: DropZone,
        owner: Any,
        bounds: Rect,
    ) {
        zones[zone] = Area(owner, bounds)
        // Things also move under a finger that stays still.
        retarget()
    }

    /** An item that moved to another list is there before its old line is gone, hence the owner. */
    fun remove(
        zone: DropZone,
        owner: Any,
    ) {
        if (zones[zone]?.owner === owner) zones.remove(zone)
    }

    fun moveTo(
        id: String,
        at: Offset,
    ) {
        // One item at a time, whatever a second finger does.
        if (item != null && item != id) return
        item = id
        pointer = at
        retarget()
    }

    /** Looks at what is under the finger: of the areas there, the smallest one counts. */
    private fun retarget() {
        val id = item ?: return
        val over = pages.at(pointer)
        pages.over = over?.takeIf { browser.state.run { selectedTab?.let { canSplit(id, it.id) } } == true }
        if (over != null) return clear()
        val (zone, area) = zones.entries.filter { pointer in it.value.bounds }.minByOrNull { it.value.bounds.run { width * height } } ?: return clear()
        val bounds = area.bounds
        val edge = edge(zone, bounds)
        val position = browser.state.dropPosition(id, zone, edge)
        val possible = position != null && browser.state.move(id, position.place, position.index) != browser.state
        target = if (possible) Target(zone, edge, bounds, position) else null
    }

    private fun edge(
        zone: DropZone,
        bounds: Rect,
    ): DropEdge {
        if (zone !is DropZone.Item) return DropEdge.INSIDE
        val across = !stacked && browser.state.run { positionOf(itemsOf(zone.id).first()) }?.place == Place.Essentials
        val part = if (across) (pointer.x - bounds.left) / bounds.width else (pointer.y - bounds.top) / bounds.height
        return when {
            zone.id in browser.state.folders && part in 0.25f..0.75f -> DropEdge.INSIDE
            part < 0.5f -> DropEdge.BEFORE
            else -> DropEdge.AFTER
        }
    }

    private fun clear() {
        target = null
    }

    fun drop() {
        // The tabs may have changed since the finger last moved.
        retarget()
        val id = item ?: return
        val position = target?.position
        val over = pages.at(pointer)
        cancel(id)
        if (position != null) browser.update { move(id, position.place, position.index) }
        // When there is no room, this says so.
        if (over != null && browser.state.run { id in tabs && id !in onScreen }) browser.split(id, side = over.inState(pages.turned))
    }

    fun cancel(id: String) {
        if (item != id) return
        item = null
        target = null
        pages.over = null
    }
}

/** Lets dragged items be dropped here. */
@Composable
fun Modifier.dropZone(
    drag: SidebarDrag,
    zone: DropZone,
): Modifier {
    val owner = remember { Any() }
    DisposableEffect(drag, zone) { onDispose { drag.remove(zone, owner) } }
    return onGloballyPositioned { drag.place(zone, owner, it.boundsInRoot()) }
}

/** A long press picks the item up; let go without moving, it opens the item's menu. */
@Composable
fun Modifier.dragItem(
    drag: SidebarDrag,
    id: String,
    onMenu: () -> Unit,
): Modifier {
    val menu by rememberUpdatedState(onMenu)
    val haptics = LocalHapticFeedback.current
    // Keeps the row alive while the list scrolls away under the finger.
    val container by rememberUpdatedState(LocalPinnableContainer.current)
    val place = remember { arrayOfNulls<LayoutCoordinates>(1) }
    return semantics {
        onLongClick(tr("Menu", "Meniu")) {
            menu()
            true
        }
    }.onGloballyPositioned { place[0] = it }
        .graphicsLayer { alpha = if (drag.item == id) 0.35f else 1f }
        .pointerInput(drag, id) {
            var travelled = Offset.Zero
            var pin: PinnableContainer.PinnedHandle? = null

            fun end() {
                pin?.release()
                pin = null
            }
            detectDragGesturesAfterLongPress(
                onDragStart = {
                    travelled = Offset.Zero
                    end()
                    pin = container?.pin()
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                },
                onDrag = { change, amount ->
                    change.consume()
                    travelled += amount
                    val at = place[0]?.takeIf { it.isAttached }
                    if (at != null && (drag.item == id || travelled.getDistance() > viewConfiguration.touchSlop)) {
                        drag.moveTo(id, at.localToRoot(change.position))
                    }
                },
                onDragEnd = {
                    end()
                    if (drag.item == id) drag.drop() else menu()
                },
                onDragCancel = {
                    end()
                    drag.cancel(id)
                },
            )
        }
}

/** Scrolls the list while something is held near its top or bottom. */
@Composable
fun ScrollWhileDragging(
    drag: SidebarDrag,
    list: LazyListState,
    bounds: () -> Rect,
) {
    val dragging = drag.item != null
    val density = LocalDensity.current
    LaunchedEffect(dragging) {
        while (dragging) {
            withFrameNanos {}
            val area = bounds()
            val edge = with(density) { 48.dp.toPx() }
            val speed = with(density) { 5.dp.toPx() }
            if (drag.pointer !in area) continue
            val step =
                when {
                    drag.pointer.y < area.top + edge -> -speed
                    drag.pointer.y > area.bottom - edge -> speed
                    else -> continue
                }
            list.scrollBy(step)
        }
    }
}

/** The dragged item under the finger and the mark where it would land. */
@Composable
fun DragOverlay(
    browser: Browser,
    drag: SidebarDrag,
) {
    val id = drag.item ?: return
    val colors = LocalChrome.current
    var origin by remember { mutableStateOf(Offset.Zero) }
    var screen by remember { mutableIntStateOf(0) }
    Box(
        Modifier.fillMaxSize().onGloballyPositioned {
            origin = it.positionInRoot()
            screen = it.findRootCoordinates().size.width
        },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val target = drag.target ?: return@Canvas
            val area = target.bounds.translate(-origin)
            val thick = 2.5.dp.toPx()

            fun line(
                at: Offset,
                size: Size,
            ) = drawRoundRect(colors.mark, at, size, CornerRadius(thick))
            // The name and the "new tab" button stand before the first place of their lists.
            val before = target.edge == DropEdge.BEFORE || target.zone is DropZone.PinnedEnd
            val after = target.edge == DropEdge.AFTER || target.zone is DropZone.PinnedStart || target.zone is DropZone.OpenStart
            when {
                !before && !after -> {
                    val alpha = if (target.zone is DropZone.OpenEnd) 0.1f else 0.28f
                    drawRoundRect(colors.mark, area.topLeft, area.size, CornerRadius(12.dp.toPx()), alpha = alpha)
                }
                target.position.place == Place.Essentials && !drag.stacked -> line(Offset(if (before) area.left - thick else area.right, area.top), Size(thick, area.height))
                else -> line(Offset(area.left, (if (before) area.top else area.bottom) - thick / 2), Size(area.width, thick))
            }
        }
        val state = browser.state
        val tabs = state.itemsOf(id).mapNotNull(state.tabs::get)
        val folder = state.folders[id]
        Row(
            Modifier
                // It may be wider than the sidebar, but not leave the screen.
                .layout { measurable, _ ->
                    val label = measurable.measure(Constraints())
                    layout(0, 0) {
                        val at = drag.pointer - Offset(20.dp.toPx(), 52.dp.toPx())
                        label.place((at.copy(x = at.x.coerceIn(0f, maxOf(0f, screen - label.width.toFloat()))) - origin).round())
                    }
                }.background(colors.popup, RowShape)
                .height(40.dp)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (tabs.isEmpty()) SpaceIcon(folder?.icon, colors.onPopup, 18.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { tabs.forEach { SiteIcon(it, browser.pages.icon(it.iconUrl)) } }
            Spacer(Modifier.width(10.dp))
            Text(
                folder?.name ?: tabs.joinToString { it.name },
                Modifier.widthIn(max = 180.dp),
                color = colors.onPopup,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
