package dev.kb896.aiusage.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.widget.FrameLayout
import dev.kb896.aiusage.Panel
import dev.kb896.aiusage.data.PanelConfig
import dev.kb896.aiusage.rear.RearDialView
import dev.kb896.aiusage.widget.LayoutMath
import dev.kb896.aiusage.widget.NormRect
import dev.kb896.aiusage.widget.PanelArea
import dev.kb896.aiusage.widget.RearWidget
import dev.kb896.aiusage.widget.WidgetInstance
import dev.kb896.aiusage.widget.WidgetPage
import dev.kb896.aiusage.widget.WidgetRegistry
import dev.kb896.aiusage.widget.WidgetsConfig

/**
 * The layout editor's canvas: the live preview of the back (a real RearDialView, via
 * PanelPreviewView, so what you arrange is what the panel draws) with the page's widgets
 * outlined over it, to be dragged, resized by their corners or pinched.
 *
 * Moves are worked out by LayoutMath — the snapping, the guides, the limits — and only the
 * finger handling is here. While a finger is down the preview is fed the layout as it
 * goes; when it lifts the result is handed to [onCommit], which saves it (and pushes it to
 * the back) and keeps it for Undo.
 *
 * The built-in clock, weather line and music page are not outlined: the panel places them
 * itself (LegacyWidgets), and an outline you cannot move would only be a puzzle.
 */
class LayoutEditorView(context: Context) : FrameLayout(context) {

    val preview = PanelPreviewView(context)
    private val overlay = Overlay(context)

    init {
        addView(preview, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addView(overlay, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    var config: PanelConfig = PanelConfig.DEFAULT
        set(value) {
            field = value
            if (working == null) preview.config = value
            overlay.invalidate()
        }

    var page: WidgetPage = WidgetPage.CLOCK
        set(value) {
            field = value
            preview.show(if (value == WidgetPage.CLOCK) RearDialView.PAGE_NOTICES else RearDialView.PAGE_MEDIA, aod = false)
            if (selected?.let { uid -> editable().none { it.first.uid == uid } } == true) select(null)
            overlay.invalidate()
        }

    /** The widget picked out, by uid. */
    var selected: String? = null
        private set

    var onSelect: ((String?) -> Unit)? = null
    var onCommit: ((WidgetsConfig) -> Unit)? = null

    fun select(uid: String?) {
        if (uid == selected) return
        selected = uid
        onSelect?.invoke(uid)
        overlay.invalidate()
    }

    /** The layout as the finger has it, while one is down; null otherwise. */
    private var working: WidgetsConfig? = null

    private fun widgets(): WidgetsConfig = working ?: config.widgetsResolved

    /** The page's widgets this editor can move, each with what it is. */
    private fun editable(): List<Pair<WidgetInstance, RearWidget>> =
        widgets().on(page).mapNotNull { inst -> WidgetRegistry.spec(inst.type)?.takeIf { !it.hostDrawn }?.let { inst to it } }

    // ---- geometry: panel area ↔ this view's pixels ----------------------------------

    private val sx get() = preview.width / Panel.WIDTH.toFloat()
    private val sy get() = preview.height / Panel.HEIGHT.toFloat()
    private val areaW get() = PanelArea.width * sx
    private val areaH get() = PanelArea.height * sy
    private val area get() = LayoutMath.Area(PanelArea.width, PanelArea.height)

    private fun toView(n: NormRect, out: RectF): RectF {
        val left = PanelArea.left * sx
        val top = PanelArea.top * sy
        out.set(left + n.l * areaW, top + n.t * areaH, left + n.r * areaW, top + n.b * areaH)
        return out
    }

    // ---- touch -------------------------------------------------------------------------

    private enum class Mode { NONE, MOVE, RESIZE }

    private var mode = Mode.NONE
    private var handle = LayoutMath.Handle.BOTTOM_RIGHT
    private var downX = 0f
    private var downY = 0f
    private var startRect: NormRect? = null
    private var guides: List<LayoutMath.Guide> = emptyList()
    private var pinching = false

    private val scaler = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        private var from: NormRect? = null
        private var total = 1f
        override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
            val uid = selected ?: return false
            from = editable().firstOrNull { it.first.uid == uid }?.let { rectOf(it) } ?: return false
            total = 1f
            pinching = true
            mode = Mode.NONE
            return true
        }
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            val uid = selected ?: return false
            val (inst, w) = editable().firstOrNull { it.first.uid == uid } ?: return false
            total *= detector.scaleFactor
            val (minW, minH) = minSize(w)
            setFrame(inst.uid, LayoutMath.pinch(from ?: return false, total, minW, minH))
            return true
        }
    })

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean = true

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        scaler.onTouchEvent(ev)
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                downX = ev.x; downY = ev.y
                pinching = false
                guides = emptyList()
                val sel = selected?.let { uid -> editable().firstOrNull { it.first.uid == uid } }
                val hitHandle = sel?.let { handleAt(rectOf(it), ev.x, ev.y) }
                if (sel != null && hitHandle != null) {
                    mode = Mode.RESIZE; handle = hitHandle; startRect = rectOf(sel)
                } else {
                    val hit = editable().reversed().firstOrNull { toView(rectOf(it), tmp).contains(ev.x, ev.y) }
                    select(hit?.first?.uid)
                    mode = if (hit != null) Mode.MOVE else Mode.NONE
                    startRect = hit?.let { rectOf(it) }
                    if (hit != null) performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                }
                working = config.widgetsResolved
            }
            MotionEvent.ACTION_MOVE -> {
                if (pinching || ev.pointerCount > 1) return true
                val uid = selected ?: return true
                val start = startRect ?: return true
                val (inst, w) = editable().firstOrNull { it.first.uid == uid } ?: return true
                val dx = (ev.x - downX) / areaW
                val dy = (ev.y - downY) / areaH
                val others = editable().filter { it.first.uid != uid }.map { rectOf(it) }
                val placed = when (mode) {
                    Mode.MOVE -> LayoutMath.move(start, dx, dy, others, area)
                    Mode.RESIZE -> {
                        val (minW, minH) = minSize(w)
                        LayoutMath.resize(start, handle, dx, dy, minW, minH, aspectOf(w), others, area)
                    }
                    Mode.NONE -> return true
                }
                // A tick each time it catches a new line: the feel of a snap, felt rather than seen.
                if (placed.guides.isNotEmpty() && placed.guides != guides) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                guides = placed.guides
                setFrame(inst.uid, placed.rect)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val result = working
                working = null
                guides = emptyList()
                val moved = mode != Mode.NONE || pinching
                mode = Mode.NONE
                pinching = false
                if (result != null && moved && result != config.widgetsResolved) {
                    performHapticFeedback(HapticFeedbackConstants.GESTURE_END)
                    onCommit?.invoke(result)
                }
                overlay.invalidate()
            }
        }
        return true
    }

    private fun setFrame(uid: String, rect: NormRect) {
        val next = widgets().withInstance(uid) { it.copy(frame = rect) }
        working = next
        preview.config = config.copy(widgets = next)
        overlay.invalidate()
    }

    private fun rectOf(p: Pair<WidgetInstance, RearWidget>): NormRect =
        p.first.frame?.sane() ?: NormRect.centred(p.second.sizes.first())

    /** The smallest a widget may be: the smallest of its sizes, a little under. */
    private fun minSize(w: RearWidget): Pair<Float, Float> =
        (w.sizes.minOf { it.w } * MIN_OF_SMALLEST).coerceAtLeast(NormRect.MIN_SIDE) to
            (w.sizes.minOf { it.h } * MIN_OF_SMALLEST).coerceAtLeast(NormRect.MIN_SIDE)

    /** Its shape in panel units, where it keeps one. */
    private fun aspectOf(w: RearWidget): Float? = if (!w.keepsAspect) null else
        w.sizes.first().let { (it.w * PanelArea.width) / (it.h * PanelArea.height) }

    private fun handleAt(n: NormRect, x: Float, y: Float): LayoutMath.Handle? {
        val r = toView(n, tmp)
        val reach = HANDLE_REACH_DP * resources.displayMetrics.density
        return LayoutMath.Handle.entries.firstOrNull { h ->
            val hx = if (h.left) r.left else r.right
            val hy = if (h.top) r.top else r.bottom
            (x - hx) * (x - hx) + (y - hy) * (y - hy) <= reach * reach
        }
    }

    private val tmp = RectF()

    // ---- drawing -------------------------------------------------------------------

    private inner class Overlay(context: Context) : View(context) {
        private val d = resources.displayMetrics.density
        private val box = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        private val guide = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ACCENT
            strokeWidth = 1f * resources.displayMetrics.density
            pathEffect = DashPathEffect(floatArrayOf(6f * resources.displayMetrics.density, 4f * resources.displayMetrics.density), 0f)
        }
        private val r = RectF()

        override fun onDraw(canvas: Canvas) {
            if (preview.width == 0) return
            // The area a widget may be in, faintly: right of the cameras.
            box.pathEffect = DashPathEffect(floatArrayOf(4f * d, 4f * d), 0f)
            box.strokeWidth = 1f * d
            box.color = 0x55FFFFFF
            r.set(PanelArea.left * sx + d, PanelArea.top * sy + d, PanelArea.right * sx - d, PanelArea.bottom * sy - d)
            canvas.drawRoundRect(r, 10f * d, 10f * d, box)
            box.pathEffect = null

            for (g in guides) {
                if (g.vertical) {
                    val x = PanelArea.left * sx + g.at * areaW
                    canvas.drawLine(x, PanelArea.top * sy, x, PanelArea.bottom * sy, guide)
                } else {
                    val y = PanelArea.top * sy + g.at * areaH
                    canvas.drawLine(PanelArea.left * sx, y, PanelArea.right * sx, y, guide)
                }
            }
            for (p in editable()) {
                val on = p.first.uid == selected
                toView(rectOf(p), r)
                box.strokeWidth = (if (on) 2f else 1f) * d
                box.color = if (on) ACCENT else 0x99FFFFFF.toInt()
                canvas.drawRoundRect(r, 8f * d, 8f * d, box)
                if (on) for (h in LayoutMath.Handle.entries) {
                    val hx = if (h.left) r.left else r.right
                    val hy = if (h.top) r.top else r.bottom
                    fill.color = 0xFFFFFFFF.toInt()
                    canvas.drawCircle(hx, hy, HANDLE_DP * d, fill)
                    fill.color = ACCENT
                    canvas.drawCircle(hx, hy, (HANDLE_DP - 1.5f) * d, fill)
                }
            }
        }
    }

    private companion object {
        /** HyperOS's blue, for what the editor itself draws. */
        const val ACCENT = 0xFF3482FF.toInt()
        const val HANDLE_DP = 7f
        const val HANDLE_REACH_DP = 22f
        const val MIN_OF_SMALLEST = 0.6f
    }
}
