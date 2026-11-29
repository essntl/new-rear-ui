package dev.kb896.aiusage.widget

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Moving and resizing a widget in the layout editor: where a drag lands once it has
 * snapped, and which guides to show for it.
 *
 * PURE, because the whole feel of an editor is in sequences of numbers — a drag that
 * catches an edge, a resize that will not go below the smallest size, a pinch that keeps a
 * dial round — and none of that can be seen by looking at one frame on a phone.
 *
 * Everything is in fractions of the usable area (PanelArea), as layouts are stored. The
 * snapping distance and the grid are set in PANEL UNITS and converted, so a snap feels the
 * same across and down even though the area is not square.
 */
object LayoutMath {

    /** How close, in panel units, an edge has to come to a line to catch on it. */
    const val SNAP_UNITS = 12f
    /** The grid everything else rests on, panel units. */
    const val GRID_UNITS = 8f

    /** A line a widget caught on: [vertical] lines are at an x, the others at a y; [at] normalised. */
    data class Guide(val vertical: Boolean, val at: Float)

    /** Where the widget is, the lines it caught on, and whether it caught any (for a haptic tick). */
    data class Placed(val rect: NormRect, val guides: List<Guide>) {
        val snapped: Boolean get() = guides.isNotEmpty()
    }

    /** The corner or edge being dragged in a resize. */
    enum class Handle(val left: Boolean, val top: Boolean, val right: Boolean, val bottom: Boolean) {
        TOP_LEFT(true, true, false, false), TOP_RIGHT(false, true, true, false),
        BOTTOM_LEFT(true, false, false, true), BOTTOM_RIGHT(false, false, true, true),
    }

    /** The area's size in panel units, which the conversions need. */
    data class Area(val width: Float, val height: Float) {
        val snapX: Float get() = SNAP_UNITS / width
        val snapY: Float get() = SNAP_UNITS / height
        val gridX: Float get() = GRID_UNITS / width
        val gridY: Float get() = GRID_UNITS / height
    }

    /**
     * [start] moved by [dx], [dy], kept inside the area, and snapped: its left edge, centre or
     * right edge onto the area's edges and centre line or another widget's ([others]) when one
     * is within reach — the nearest wins, and shows its guide — and otherwise onto the grid.
     */
    fun move(start: NormRect, dx: Float, dy: Float, others: List<NormRect>, area: Area): Placed {
        val w = start.width
        val h = start.height
        val rawL = (start.l + dx).coerceIn(0f, 1f - w)
        val rawT = (start.t + dy).coerceIn(0f, 1f - h)
        val xs = lines(others, vertical = true)
        val ys = lines(others, vertical = false)
        val (l, gx) = snapSpan(rawL, w, xs, area.snapX, area.gridX)
        val (t, gy) = snapSpan(rawT, h, ys, area.snapY, area.gridY)
        val guides = listOfNotNull(gx?.let { Guide(true, it) }, gy?.let { Guide(false, it) })
        return Placed(NormRect(l, t, l + w, t + h), guides)
    }

    /**
     * [start] resized by dragging [handle] by [dx], [dy]: never smaller than [minW] x [minH],
     * never outside the area, the moving edges snapped as a move's are — and with
     * [aspect] (width over height, in panel units) the shape kept, the corner following the
     * larger of the two movements.
     */
    fun resize(
        start: NormRect, handle: Handle, dx: Float, dy: Float,
        minW: Float, minH: Float, aspect: Float?, others: List<NormRect>, area: Area,
    ): Placed {
        var l = start.l; var t = start.t; var r = start.r; var b = start.b
        // An edge held at a limit (the smallest size, the area's edge) stays exactly there:
        // snapping it to the grid would nudge the widget past what it was stopped at.
        val freeL = handle.left && (start.l + dx) in 0f..(r - minW)
        val freeR = handle.right && (start.r + dx) in (l + minW)..1f
        val freeT = handle.top && (start.t + dy) in 0f..(b - minH)
        val freeB = handle.bottom && (start.b + dy) in (t + minH)..1f
        if (handle.left) l = (l + dx).coerceIn(0f, r - minW)
        if (handle.right) r = (r + dx).coerceIn(l + minW, 1f)
        if (handle.top) t = (t + dy).coerceIn(0f, b - minH)
        if (handle.bottom) b = (b + dy).coerceIn(t + minH, 1f)
        val guides = ArrayList<Guide>()
        val xs = lines(others, vertical = true)
        val ys = lines(others, vertical = false)
        if (aspect == null) {
            if (freeL) snapEdge(l, xs, area.snapX, area.gridX).let { (v, g) -> if (v <= r - minW) { l = v; g?.let { guides += Guide(true, it) } } }
            if (freeR) snapEdge(r, xs, area.snapX, area.gridX).let { (v, g) -> if (v >= l + minW) { r = v; g?.let { guides += Guide(true, it) } } }
            if (freeT) snapEdge(t, ys, area.snapY, area.gridY).let { (v, g) -> if (v <= b - minH) { t = v; g?.let { guides += Guide(false, it) } } }
            if (freeB) snapEdge(b, ys, area.snapY, area.gridY).let { (v, g) -> if (v >= t + minH) { b = v; g?.let { guides += Guide(false, it) } } }
            return Placed(NormRect(l, t, r, b), guides)
        }
        // Keeping the shape: the size the finger asks for, by whichever way it moved further,
        // then the other side made to match — anchored at the corner opposite the handle.
        val k = area.width / area.height // normalised height per normalised width, for a square in panel units
        val wantW = r - l
        val wantH = b - t
        var nw = maxOf(wantW, wantH * aspect / k)
        var nh = nw * k / aspect
        // Within the room on the anchored side, and not below the minimum.
        val roomW = if (handle.left) start.r else 1f - start.l
        val roomH = if (handle.top) start.b else 1f - start.t
        val fit = minOf(1f, roomW / nw, roomH / nh)
        nw *= fit; nh *= fit
        if (nw < minW || nh < minH) {
            val grow = maxOf(minW / nw, minH / nh)
            nw *= grow; nh *= grow
        }
        l = if (handle.left) start.r - nw else start.l
        r = l + nw
        t = if (handle.top) start.b - nh else start.t
        b = t + nh
        return Placed(NormRect(l, t, r, b).sane(minOf(minW, minH)), emptyList())
    }

    /**
     * [start] scaled by [scale] about its centre (a pinch): the shape kept, never below
     * [minW] x [minH], and moved back inside the area if it grew past an edge.
     */
    fun pinch(start: NormRect, scale: Float, minW: Float, minH: Float): NormRect {
        val s0 = scale.coerceIn(0.2f, 5f)
        val s = maxOf(s0, minW / start.width, minH / start.height).let { minOf(it, 1f / start.width, 1f / start.height) }
        val w = start.width * s
        val h = start.height * s
        val l = (start.cx - w / 2f).coerceIn(0f, 1f - w)
        val t = (start.cy - h / 2f).coerceIn(0f, 1f - h)
        return NormRect(l, t, l + w, t + h)
    }

    /** The lines that can be caught: the area's edges and centre, and every other widget's. */
    private fun lines(others: List<NormRect>, vertical: Boolean): List<Float> = buildList {
        add(0f); add(0.5f); add(1f)
        for (o in others) if (vertical) { add(o.l); add(o.cx); add(o.r) } else { add(o.t); add(o.cy); add(o.b) }
    }

    /**
     * A span starting at [start], [size] long: its start, middle or end caught on the nearest
     * of [lines] within [reach], else its start on the [grid]. The caught line, or null.
     */
    private fun snapSpan(start: Float, size: Float, lines: List<Float>, reach: Float, grid: Float): Pair<Float, Float?> {
        var best: Float? = null
        var bestShift = 0f
        for (line in lines) for (k in floatArrayOf(0f, 0.5f, 1f)) {
            val shift = line - (start + size * k)
            if (abs(shift) <= reach && (best == null || abs(shift) < abs(bestShift))) {
                best = line; bestShift = shift
            }
        }
        if (best != null) return (start + bestShift).coerceIn(0f, 1f - size) to best
        return onGrid(start, grid).coerceIn(0f, 1f - size) to null
    }

    /** One edge at [at]: onto the nearest of [lines] within [reach], else the grid. */
    private fun snapEdge(at: Float, lines: List<Float>, reach: Float, grid: Float): Pair<Float, Float?> {
        val near = lines.minByOrNull { abs(it - at) }
        if (near != null && abs(near - at) <= reach) return near to near
        return onGrid(at, grid).coerceIn(0f, 1f) to null
    }

    private fun onGrid(v: Float, grid: Float): Float = if (grid <= 0f) v else (v / grid).roundToInt() * grid
}

/**
 * The editor's history: every committed layout, so Undo walks back through them. Bounded —
 * an editor session is minutes, not hours. Pure.
 */
class LayoutHistory<T>(initial: T, private val limit: Int = 50) {
    private val past = ArrayDeque<T>()
    var current: T = initial
        private set

    val canUndo: Boolean get() = past.isNotEmpty()

    /** [next] becomes the layout; the one before it can be gone back to. Nothing if it is the same. */
    fun commit(next: T) {
        if (next == current) return
        past.addLast(current)
        while (past.size > limit) past.removeFirst()
        current = next
    }

    /** Back one step; the layout now, or null if there was nothing to go back to. */
    fun undo(): T? {
        val prev = past.removeLastOrNull() ?: return null
        current = prev
        return prev
    }
}
