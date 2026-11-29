package dev.kb896.aiusage.widget

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.SweepGradient
import dev.kb896.aiusage.rear.NativeKit
import java.util.Calendar
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * AN ANALOG CLOCK WITH A GLOWING DIAL (the reference's green one): a disc lit from its lower
 * right by one colour and falling to near-black across it, no numerals, two thin hands set
 * off from the centre by a small gap, and a seconds hand if wanted.
 *
 * The light is a few overlapping radial gradients rather than one, so it reads as light on
 * glass rather than as a coloured circle; the rim is a hairline that catches the same light.
 * In always-on (style.dim) the glow falls back to a faint rim and the hands stay.
 */
class GlowClockWidget : RearWidget() {
    override val id = ID
    override val displayName = "Glow clock"
    override val description = "An analog dial lit by one colour, no numerals"
    override val sizes = listOf(WidgetSize(0.84f, 0.9f), WidgetSize(0.55f, 0.59f))
    override val keepsAspect = true
    override val options = listOf(
        WidgetOption.Choice(
            "style", "Style",
            listOf(WidgetOption.Choice.Item(FILL, "Fill"), WidgetOption.Choice.Item(DISC, "Disc")),
            default = FILL,
            summary = "Fill lets the glow spread across the page behind the dial",
        ),
        WidgetOption.Choice("glow", "Glow", GLOWS.map { WidgetOption.Choice.Item(it.first, it.second) }, default = "green"),
        WidgetOption.Toggle("seconds", "Seconds hand", default = false),
    )

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val cal: Calendar = Calendar.getInstance()

    /** The glow chosen. */
    private fun glowOf(frame: WidgetFrame): Int = colourOf(frame.settings.choice("glow"))

    /**
     * FILL: the dial's light spreads across the whole page, as the reference's does — brightest
     * past the dial's lower right, falling through the colour into black at the far corners.
     */
    override fun drawBackdrop(canvas: Canvas, panel: android.graphics.RectF, frame: WidgetFrame) {
        if (frame.settings.choice("style") != FILL) return
        val b = frame.bounds
        val r = min(b.width(), b.height()) / 2f
        val glow = glowOf(frame)
        val awake = 1f - frame.style.dim
        paint.style = Paint.Style.FILL
        paint.shader = RadialGradient(
            b.centerX() + 0.45f * r, b.centerY() + 0.7f * r, maxOf(panel.width(), panel.height()) * 0.95f,
            intArrayOf(
                NativeKit.alpha(NativeKit.mix(glow, NativeKit.WHITE, 0.1f), (0xF0 * awake).toInt()),
                NativeKit.alpha(glow, (0xC0 * awake).toInt()),
                NativeKit.alpha(NativeKit.mix(glow, NativeKit.BLACK, 0.6f), (0xA0 * awake).toInt()),
                NativeKit.alpha(NativeKit.BLACK, 0),
            ),
            floatArrayOf(0f, 0.3f, 0.66f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(panel, paint)
        paint.shader = null
    }

    override fun draw(canvas: Canvas, frame: WidgetFrame) {
        val b = frame.bounds
        val r = min(b.width(), b.height()) / 2f * 0.98f
        val cx = b.centerX()
        val cy = b.centerY()
        val choice = frame.settings.choice("glow")
        val glow = if (choice == ACCENT) frame.style.accent else colourOf(choice)
        val awake = 1f - frame.style.dim

        // ---- the dial ----
        paint.style = Paint.Style.FILL
        paint.shader = RadialGradient(
            cx + 0.42f * r, cy + 0.72f * r, 1.6f * r,
            intArrayOf(
                NativeKit.mix(glow, NativeKit.WHITE, 0.18f),
                glow,
                NativeKit.mix(glow, NativeKit.BLACK, 0.62f),
                NativeKit.mix(glow, NativeKit.BLACK, 0.88f),
            ),
            floatArrayOf(0f, 0.28f, 0.66f, 1f),
            Shader.TileMode.CLAMP,
        )
        // On the filled page the dial is a lens in the light, not the light itself: lighter,
        // so the field round it shows through and the rim gives it its edge.
        val fill = frame.settings.choice("style") == FILL
        paint.alpha = (255 * (0.18f + 0.82f * awake) * (if (fill) 0.55f else 1f)).toInt()
        canvas.drawCircle(cx, cy, r, paint)
        // A second light from the top left, faint, so the dial has a curve to it.
        paint.shader = RadialGradient(cx - 0.55f * r, cy - 0.65f * r, 0.9f * r,
            NativeKit.alpha(NativeKit.mix(glow, NativeKit.WHITE, 0.4f), (0x30 * awake).toInt()), 0, Shader.TileMode.CLAMP)
        paint.alpha = 255
        canvas.drawCircle(cx, cy, r, paint)
        // The rim: a hairline catching the same light, brightest where the glow is.
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = r * 0.012f
        paint.shader = SweepGradient(cx, cy,
            intArrayOf(NativeKit.alpha(glow, 0x40), NativeKit.alpha(NativeKit.mix(glow, NativeKit.WHITE, 0.5f), 0xCC), NativeKit.alpha(glow, 0x40), NativeKit.alpha(glow, 0x18), NativeKit.alpha(glow, 0x40)),
            floatArrayOf(0f, 0.12f, 0.35f, 0.65f, 1f))
        canvas.drawCircle(cx, cy, r - paint.strokeWidth / 2f, paint)
        paint.shader = null

        // ---- the hands ----
        cal.timeInMillis = frame.wallMs
        val s = cal.get(Calendar.SECOND) + cal.get(Calendar.MILLISECOND) / 1000f
        val m = cal.get(Calendar.MINUTE) + s / 60f
        val h = cal.get(Calendar.HOUR) + m / 60f
        val handInk = NativeKit.mix(glow, NativeKit.WHITE, 0.78f)
        hand(canvas, cx, cy, h / 12f, 0.10f * r, 0.50f * r, 0.055f * r, handInk)
        hand(canvas, cx, cy, m / 60f, 0.10f * r, 0.80f * r, 0.030f * r, NativeKit.mix(glow, NativeKit.WHITE, 0.9f))
        if (frame.settings.bool("seconds")) {
            hand(canvas, cx, cy, s / 60f, -0.12f * r, 0.86f * r, 0.011f * r, NativeKit.mix(glow, NativeKit.WHITE, 0.35f))
        }
        // The pivot: a small ring, the gap in the hands' middle closed by nothing but it.
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 0.014f * r
        paint.color = handInk
        canvas.drawCircle(cx, cy, 0.035f * r, paint)
        paint.style = Paint.Style.FILL
    }

    private fun hand(canvas: Canvas, cx: Float, cy: Float, turn: Float, from: Float, to: Float, width: Float, color: Int) {
        val a = (turn * 2.0 * Math.PI - Math.PI / 2.0)
        val dx = cos(a).toFloat(); val dy = sin(a).toFloat()
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeWidth = width
        paint.color = color
        canvas.drawLine(cx + dx * from, cy + dy * from, cx + dx * to, cy + dy * to, paint)
    }

    override fun animating(frame: WidgetFrame): Boolean = frame.settings.bool("seconds") && frame.style.dim < 0.5f

    companion object {
        const val ID = "clock.glow"
        const val FILL = "fill"
        const val DISC = "disc"

        /** The glows on offer, id to name; the ids are saved, never rename one. Colours in [COLOURS]. */
        val GLOWS = listOf(
            "green" to "Green", "teal" to "Teal", "blue" to "Blue",
            "violet" to "Violet", "amber" to "Amber", "rose" to "Rose",
            ACCENT to "Accent",
        )

        /** The panel's accent (PanelConfig.look), whatever it is now. */
        const val ACCENT = "accent"

        private val COLOURS = mapOf(
            "green" to 0xFF2FD67B.toInt(), "teal" to 0xFF22C7C0.toInt(), "blue" to 0xFF3D7BFF.toInt(),
            "violet" to 0xFF9B6BFF.toInt(), "amber" to 0xFFFFA931.toInt(), "rose" to 0xFFFF5C7A.toInt(),
        )

        fun colourOf(id: String): Int = COLOURS[id] ?: COLOURS.getValue("green")
    }
}
