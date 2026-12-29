package dev.zenmobile.browser.model

import kotlin.math.abs

/** Zen's own limit. */
const val MAX_PANES = 4

/** The least share of its line a pane can be made to have, per cent. */
private const val MIN_SIZE = 15f

/** How the panes are laid out at first: Zen's `gridType`. */
enum class Grid(val zen: String) {
    GRID("grid"),

    /** Next to each other. */
    ROW("vsep"),

    /** One under another. */
    COLUMN("hsep"),
    ;

    companion object {
        fun of(zen: String?): Grid = entries.firstOrNull { it.zen == zen } ?: GRID
    }
}

enum class Side {
    LEFT,
    TOP,
    RIGHT,
    BOTTOM,
    ;

    companion object {
        /** The side a point belongs to, as in Zen: within a quarter from an edge. Both from 0 to 1; null is the middle. */
        fun at(
            x: Float,
            y: Float,
        ): Side? = listOf(LEFT to x, TOP to y, RIGHT to 1 - x, BOTTOM to 1 - y).minBy { it.second }.takeIf { it.second < 0.25f }?.first
    }

    val across: Boolean get() = this == LEFT || this == RIGHT
    val before: Boolean get() = this == LEFT || this == TOP

    /** The same side in a split that is [Split.turned]. */
    fun turned(): Side =
        when (this) {
            LEFT -> TOP
            TOP -> LEFT
            RIGHT -> BOTTOM
            BOTTOM -> RIGHT
        }
}

/** A part of a split. */
sealed interface Pane {
    /** Its share of the line it is in, per cent. */
    val size: Float

    data class Leaf(
        val tabId: String,
        override val size: Float,
    ) : Pane

    /** At least two panes next to each other ([across]) or one under another; their sizes add up to 100. */
    data class Line(
        val across: Boolean,
        val panes: List<Pane>,
        override val size: Float = 100f,
    ) : Pane
}

/** A part of the space the panes have, from 0 to 1 both ways. */
data class Area(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
}

/** The border after the pane [index] of the line [path] leads to; it can be dragged. */
data class Gap(
    /** Which pane to take in each line, from the outermost one. */
    val path: List<Int>,
    val index: Int,
    /** Whether the panes are next to each other: then the border is a vertical one. */
    val across: Boolean,
    /** Without any thickness. */
    val area: Area,
    /** The length of the line, as a part of the space. */
    val span: Float,
)

/** Tabs shown side by side, two to four. In Zen's `split` record [id] is `splitId` and [grid] is `gridType`. */
data class Split(
    val id: String,
    val layout: Pane.Line,
    val grid: Grid = Grid.GRID,
) {
    /** In order: line by line. */
    val tabs: List<String> = leaves(layout)

    /** This split as [grid] lays it out, with even sizes. */
    fun laidOut(grid: Grid): Split = of(id, tabs, grid)

    /** What is left with only the tabs that [keep] says; null when that is no split any more. */
    fun keeping(keep: (String) -> Boolean): Split? {
        if (tabs.all(keep)) return this
        return (kept(layout, keep)?.let(::simple) as? Pane.Line)?.let { copy(layout = it) }
    }

    /** With one more tab on some [side] of the tab [beside] or, without one, of everything; without a side at the end. */
    fun adding(
        tabId: String,
        beside: String? = null,
        side: Side? = null,
    ): Split {
        if (side == null || (beside == null && side.across == layout.across)) {
            val count = layout.panes.size
            val others = layout.panes.map { it.sized(it.size * count / (count + 1)) }
            val new = listOf(Pane.Leaf(tabId, 100f / (count + 1)))
            return copy(layout = layout.copy(panes = if (side?.before == true) new + others else others + new))
        }
        if (beside == null) {
            val halves = listOf(layout.sized(50f), Pane.Leaf(tabId, 50f))
            return copy(layout = Pane.Line(side.across, if (side.before) halves.reversed() else halves))
        }
        return copy(layout = simple(inserted(layout, tabId, beside, side)) as Pane.Line)
    }

    /** With a tab dragged over another one: to its [side], or without one into its place. As in Zen. */
    fun moving(
        tabId: String,
        over: String,
        side: Side?,
    ): Split {
        val mine = lineOf(tabId) ?: return this
        val theirs = lineOf(over) ?: return this
        if (tabId == over) return this
        if (mine === theirs && (side == null || side.across == mine.across)) {
            val from = mine.panes.indexOfFirst { it.isLeaf(tabId) }
            val to = mine.panes.indexOfFirst { it.isLeaf(over) }
            val after = if (side == null) from < to else !side.before
            val order = mine.panes.toMutableList().apply { add(to - (if (from < to) 1 else 0) + (if (after) 1 else 0), removeAt(from)) }
            return ordered(mine, order)
        }
        if (side == null) return copy(layout = renamed(layout) { if (it == tabId) over else if (it == over) tabId else it } as Pane.Line)
        // Two that only change how they lie are no split in between.
        val rest = kept(layout) { it != tabId }?.let(::simple) ?: return this
        return copy(layout = simple(inserted(rest, tabId, over, side)) as Pane.Line)
    }

    /** With a tab's pane and the one [by] places after it in the same line in each other's place. */
    fun shifting(
        tabId: String,
        by: Int,
    ): Split {
        val line = lineOf(tabId) ?: return this
        val from = line.panes.indexOfFirst { it.isLeaf(tabId) }
        val to = from + by
        if (to !in line.panes.indices) return this
        return ordered(line, line.panes.toMutableList().apply { this[from] = line.panes[to]; this[to] = line.panes[from] })
    }

    /** With a border moved [by] per cent of its line's length; the panes there get no smaller than a few of them. */
    fun resizing(
        gap: Gap,
        by: Float,
    ): Split = copy(layout = resized(layout, gap.path, gap.index, by))

    /** Laid on its side: what is next to each other gets one under another. */
    fun turned(): Split = copy(layout = turned(layout) as Pane.Line)

    /** The line a tab's pane is in. */
    fun lineOf(tabId: String): Pane.Line? = lineOf(layout, tabId)

    /** Where each tab is, by id. */
    fun areas(): Map<String, Area> = buildMap { arrange(layout, WHOLE, emptyList(), { id, area -> put(id, area) }, {}) }

    fun gaps(): List<Gap> = buildList { arrange(layout, WHOLE, emptyList(), { _, _ -> }, ::add) }

    /** The panes of [line] in another order; the sizes stay where they are. */
    private fun ordered(
        line: Pane.Line,
        order: List<Pane>,
    ): Split = copy(layout = replaced(layout, line, line.copy(panes = order.mapIndexed { index, pane -> pane.sized(line.panes[index].size) })) as Pane.Line)

    companion object {
        /** A split from what was kept of it; null when that makes none. */
        fun read(
            id: String,
            layout: Pane.Line,
            grid: Grid,
        ): Split? {
            val tabs = leaves(layout)
            if (tabs.size > 1 && tabs.size == tabs.toSet().size && sizes(layout).all { it > 0 && it <= 100 }) {
                (simple(layout) as? Pane.Line)?.let { return Split(id, it, grid) }
            }
            return tabs.distinct().takeIf { it.size > 1 }?.let { of(id, it, grid) }
        }

        private fun sizes(pane: Pane): List<Float> = listOf(pane.size) + (pane as? Pane.Line)?.panes.orEmpty().flatMap(::sizes)

        private val WHOLE = Area(0f, 0f, 1f, 1f)

        /** As Zen lays it out; at least two [tabs]. */
        fun of(
            id: String,
            tabs: List<String>,
            grid: Grid = Grid.GRID,
        ): Split {
            val even = tabs.map { Pane.Leaf(it, 100f / tabs.size) }
            val layout =
                when {
                    grid == Grid.COLUMN -> Pane.Line(across = false, even)
                    grid == Grid.ROW || tabs.size == 2 -> Pane.Line(across = true, even)
                    else -> {
                        val pairs = tabs.chunked(2)
                        val width = 100f / pairs.size
                        Pane.Line(across = true, pairs.map { pair -> if (pair.size == 1) Pane.Leaf(pair[0], width) else Pane.Line(across = false, pair.map { Pane.Leaf(it, 50f) }, width) })
                    }
                }
            return Split(id, layout, grid)
        }

        private fun leaves(pane: Pane): List<String> =
            when (pane) {
                is Pane.Leaf -> listOf(pane.tabId)
                is Pane.Line -> pane.panes.flatMap(::leaves)
            }

        private fun Pane.isLeaf(tabId: String): Boolean = this is Pane.Leaf && this.tabId == tabId

        private fun Pane.sized(size: Float): Pane =
            when (this) {
                is Pane.Leaf -> copy(size = size)
                is Pane.Line -> copy(size = size)
            }

        /** No line has a single pane or is in a line of its own direction, and all sizes add up. */
        private fun simple(pane: Pane): Pane {
            if (pane !is Pane.Line) return pane
            val panes =
                pane.panes.map(::simple).flatMap { inner ->
                    if (inner is Pane.Line && inner.across == pane.across) inner.panes.map { it.sized(it.size * inner.size / 100) } else listOf(inner)
                }
            val total = panes.sumOf { it.size.toDouble() }.toFloat()
            val exact = abs(total - 100) < 0.01f
            return panes.singleOrNull()?.sized(pane.size) ?: pane.copy(panes = if (exact) panes else panes.map { it.sized(it.size * 100 / total) })
        }

        private fun kept(
            pane: Pane,
            keep: (String) -> Boolean,
        ): Pane? =
            when (pane) {
                is Pane.Leaf -> pane.takeIf { keep(it.tabId) }
                is Pane.Line -> pane.panes.mapNotNull { kept(it, keep) }.ifEmpty { null }?.let { pane.copy(panes = it) }
            }

        private fun inserted(
            pane: Pane,
            tabId: String,
            beside: String,
            side: Side,
        ): Pane =
            when {
                pane is Pane.Line -> pane.copy(panes = pane.panes.map { inserted(it, tabId, beside, side) })
                pane.isLeaf(beside) -> {
                    val halves = listOf(pane.sized(50f), Pane.Leaf(tabId, 50f))
                    Pane.Line(side.across, if (side.before) halves.reversed() else halves, pane.size)
                }
                else -> pane
            }

        private fun renamed(
            pane: Pane,
            name: (String) -> String,
        ): Pane =
            when (pane) {
                is Pane.Leaf -> pane.copy(tabId = name(pane.tabId))
                is Pane.Line -> pane.copy(panes = pane.panes.map { renamed(it, name) })
            }

        private fun replaced(
            pane: Pane,
            old: Pane.Line,
            new: Pane.Line,
        ): Pane =
            when {
                pane === old -> new
                pane is Pane.Line -> pane.copy(panes = pane.panes.map { replaced(it, old, new) })
                else -> pane
            }

        private fun turned(pane: Pane): Pane = if (pane is Pane.Line) pane.copy(across = !pane.across, panes = pane.panes.map(::turned)) else pane

        private fun lineOf(
            line: Pane.Line,
            tabId: String,
        ): Pane.Line? = if (line.panes.any { it.isLeaf(tabId) }) line else line.panes.firstNotNullOfOrNull { if (it is Pane.Line) lineOf(it, tabId) else null }

        private fun resized(
            line: Pane.Line,
            path: List<Int>,
            gap: Int,
            by: Float,
        ): Pane.Line {
            if (path.isNotEmpty()) {
                val inner = line.panes.getOrNull(path[0]) as? Pane.Line ?: return line
                return line.copy(panes = line.panes.toMutableList().apply { this[path[0]] = resized(inner, path.drop(1), gap, by) })
            }
            if (gap !in 0 until line.panes.lastIndex) return line
            // Those behind the border make room, the nearest one first; the one before it gets it all.
            val sizes = line.panes.map { it.size }.toMutableList()
            val step = if (by < 0) -1 else 1
            var wanted = abs(by)
            var at = if (by < 0) gap else gap + 1
            while (wanted > 0 && at in sizes.indices) {
                val given = minOf(wanted, (sizes[at] - MIN_SIZE).coerceAtLeast(0f))
                sizes[at] -= given
                wanted -= given
                at += step
            }
            sizes[if (by < 0) gap + 1 else gap] += abs(by) - wanted
            return line.copy(panes = line.panes.mapIndexed { index, pane -> pane.sized(sizes[index]) })
        }

        private fun arrange(
            pane: Pane,
            area: Area,
            path: List<Int>,
            onPane: (String, Area) -> Unit,
            onGap: (Gap) -> Unit,
        ) {
            if (pane is Pane.Leaf) onPane(pane.tabId, area)
            if (pane !is Pane.Line) return
            val span = if (pane.across) area.width else area.height
            var start = if (pane.across) area.left else area.top
            pane.panes.forEachIndexed { index, inner ->
                val last = index == pane.panes.lastIndex
                val end = if (last) (if (pane.across) area.right else area.bottom) else start + span * inner.size / 100
                arrange(inner, if (pane.across) area.copy(left = start, right = end) else area.copy(top = start, bottom = end), path + index, onPane, onGap)
                if (!last) onGap(Gap(path, index, pane.across, if (pane.across) area.copy(left = end, right = end) else area.copy(top = end, bottom = end), span))
                start = end
            }
        }
    }
}

// The splits of a state

/** The split a tab is in. */
fun BrowserState.splitOf(tabId: String?): Split? = if (tabId == null) null else splits.values.firstOrNull { tabId in it.tabs }

/** The tabs on screen, in order: the selected one with those beside it. */
val BrowserState.onScreen: List<String>
    get() = selectedTab?.id?.let { splitOf(it)?.tabs ?: listOf(it) }.orEmpty()

/** Changes a split's layout, but not which tabs are in it. */
fun BrowserState.editSplit(
    id: String,
    change: (Split) -> Split,
): BrowserState {
    val split = splits[id] ?: return this
    val new = change(split)
    if (new == split || new.id != id || new.tabs.toSet() != split.tabs.toSet()) return this
    return copy(splits = splits + (id to new)).tidied()
}

/** Whether one more tab can be shown beside this one. */
fun BrowserState.hasRoomBeside(tabId: String): Boolean = tabId in tabs && (splitOf(tabId)?.tabs?.size ?: 1) < MAX_PANES

/** Whether [splitWith] would do it. */
fun BrowserState.canSplit(
    tabId: String,
    beside: String,
): Boolean = tabId != beside && tabId in tabs && hasRoomBeside(beside) && splitOf(beside)?.tabs.orEmpty().none { it == tabId }

/**
 * Shows a tab on some [side] of another one ([beside]) or of its [whole] split, or without a side
 * wherever there is room, and selects it. As in Zen, a split is made of tabs of one kind: when they aren't, ordinary copies of
 * the pinned ones and Essentials go there; an ordinary tab that joins a pinned split gets pinned.
 * Returns the state unchanged when it can't be done.
 */
fun BrowserState.splitWith(
    tabId: String,
    beside: String,
    side: Side? = null,
    whole: Boolean = false,
): BrowserState {
    if (!canSplit(tabId, beside)) return this
    val mine = positionOf(tabId)?.place ?: return this
    val theirs = positionOf(beside)?.place ?: return this
    // Essentials of another container are another list.
    val alike = kindOf(mine) == kindOf(theirs) && (mine != Place.Essentials || tabs[tabId]?.container == tabs[beside]?.container)
    // Nothing joins a split of Essentials but another one.
    val there = splitOf(beside)?.takeIf { alike || theirs != Place.Essentials }
    var state = this

    fun copied(id: String): String {
        val copy = tabs.getValue(id).copy(id = BrowserState.newId(), homeUrl = null, unsent = null)
        state = state.openTab(copy, (spaceOf(beside) ?: currentSpace).id, select = false, container = copy.container)
        return copy.id
    }
    val first = if (there != null || alike || theirs is Place.Open) beside else copied(beside)
    val second = if (alike || mine is Place.Open) tabId else copied(tabId)
    val place = state.positionOf(first)?.place ?: return this
    val moved = state.move(second, place, (state.items(place) - second).indexOf(first) + 1)
    // There may be no room among Essentials.
    if (moved.positionOf(second)?.place != place) return this
    val split =
        there?.adding(second, first.takeUnless { whole }, side) ?: Split.of(
            BrowserState.newId(),
            if (side?.before == true) listOf(second, first) else listOf(first, second),
            if (side == null) Grid.GRID else if (side.across) Grid.ROW else Grid.COLUMN,
        )
    return moved.copy(splits = moved.splits + (split.id to split)).tidied().selectTab(second)
}

/** Takes a tab out of its split; it stays right after it. */
fun BrowserState.takeOut(tabId: String): BrowserState {
    val split = splitOf(tabId) ?: return this
    val place = positionOf(tabId)?.place ?: return this
    val last = split.tabs.last { it != tabId }
    return move(tabId, place, (items(place) - tabId).indexOf(last) + 1)
}

/** Its tabs stay where they are. */
fun BrowserState.unsplit(id: String): BrowserState = if (id in splits) copy(splits = splits - id) else this

/** Without a tab in its split, wherever the tab is. */
internal fun BrowserState.leavingSplit(tabId: String): BrowserState {
    val split = splitOf(tabId) ?: return this
    val left = split.keeping { it != tabId }
    return copy(splits = if (left == null) splits - split.id else splits + (split.id to left))
}

/**
 * Sees to it that every split is one: at least two tabs of the same list, standing there together
 * in the split's order, and none of them in another split; of two the first one keeps a tab.
 */
internal fun BrowserState.tidied(): BrowserState {
    if (splits.isEmpty()) return this
    val taken = mutableSetOf<String>()
    val whole =
        splits.values.mapNotNull { split ->
            val places = split.tabs.associateWith { positionOf(it)?.place }
            val place = split.tabs.firstNotNullOfOrNull { id -> places[id]?.takeIf { id !in taken } }
            split.keeping { it in tabs && it !in taken && places[it] == place }?.also { taken += it.tabs }
        }
    val state = if (whole.size == splits.size && whole.all { splits[it.id] == it }) this else copy(splits = whole.associateBy { it.id })
    return whole.fold(state) { all, split -> all.gathered(split) }
}

private fun BrowserState.gathered(split: Split): BrowserState {
    val at = split.tabs.mapNotNull(::positionOf).minByOrNull { it.index } ?: return this
    val items = items(at.place)
    if (items.subList(at.index, minOf(at.index + split.tabs.size, items.size)) == split.tabs) return this
    return editItems(at.place) { (it - split.tabs.toSet()).toMutableList().apply { addAll(at.index, split.tabs) } }
}

private enum class Kind { ESSENTIAL, PINNED, OPEN }

private fun kindOf(place: Place): Kind =
    when (place) {
        Place.Essentials -> Kind.ESSENTIAL
        is Place.Open -> Kind.OPEN
        is Place.Pinned, is Place.InFolder -> Kind.PINNED
    }
