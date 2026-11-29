package dev.kb896.aiusage.rear

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface

/**
 * The few pieces every new surface on the back is built from, so they agree: the time
 * pill, a line of text that fades out instead of being cut, the soft glow, the spinner.
 *
 * WHY A KIT. The reference screens (HyperOS's own back-screen cards) read as one system
 * because the same pill sits in the same corner at the same size on every one of them,
 * and the same glow sits behind every card. Drawn ad hoc per surface they drift by a few
 * units each, which is exactly the difference between native and nearly. So there is one
 * of each, here, and the music player, the live cards and the widgets all call it.
 *
 * Measurements are panel units, read off the reference renders at 904 x 572.
 */
object NativeKit {

    /** The corner radius of every card and tile on a native surface. */
    const val RADIUS = 28f

    /** Breathing room from the panel's right and top edges, and right of the cutout. */
    const val EDGE = 34f
    const val CUTOUT_GAP = 40f

    // ---- the time pill ---------------------------------------------------------------

    const val PILL_H = 44f
    const val PILL_TEXT = 26f
    const val PILL_PAD_X = 18f
    /** The pill's fill: white at this alpha over whatever is behind. */
    const val PILL_ALPHA = 0x2E

    /**
     * The time, small, in a rounded pill, its top right at [right], [top] — the one in the
     * corner of every reference screen. Returns its left edge, so what sits beside it can
     * keep clear.
     */
    fun timePill(canvas: Canvas, text: String, right: Float, top: Float, paint: Paint, ink: Int = WHITE): Float {
        paint.textSize = PILL_TEXT
        paint.textAlign = Paint.Align.LEFT
        paint.shader = null
        val w = paint.measureText(text) + PILL_PAD_X * 2f
        pill.set(right - w, top, right, top + PILL_H)
        paint.style = Paint.Style.FILL
        paint.color = (ink and RGB) or (PILL_ALPHA shl 24)
        canvas.drawRoundRect(pill, PILL_H / 2f, PILL_H / 2f, paint)
        paint.color = (ink and RGB) or (0xF2 shl 24)
        // Centred on the cap height, not the em box: digits have no descenders.
        canvas.drawText(text, pill.left + PILL_PAD_X, pill.centerY() + capHeight(paint) / 2f, paint)
        return pill.left
    }

    private val pill = RectF()

    // ---- text that fades instead of being cut ----------------------------------------

    /** How wide the fade at the end of an over-long line is. */
    const val FADE_W = 44f

    /**
     * [text] left-aligned at [x], [baseline], no wider than [max]: when it does not fit it
     * runs to the edge and FADES there, the way HyperOS sets a long title — never an
     * ellipsis cutting a glyph in half. Returns the width drawn.
     */
    fun fadeText(canvas: Canvas, text: String, x: Float, baseline: Float, max: Float, paint: Paint, scroll: Float = 0f): Float {
        val w = paint.measureText(text)
        paint.textAlign = Paint.Align.LEFT
        if (w <= max && scroll == 0f) {
            canvas.drawText(text, x, baseline, paint)
            return w
        }
        val top = baseline - paint.textSize * 1.2f
        val bottom = baseline + paint.textSize * 0.4f
        val layer = canvas.saveLayer(x, top, x + max, bottom, null)
        canvas.clipRect(x, top, x + max, bottom)
        canvas.drawText(text, x - scroll, baseline, paint)
        // Fade the trailing edge out; a scrolled line fades its leading edge too, so the
        // words slide out from under a soft edge instead of being sliced by a hard one.
        fadePaint.shader = LinearGradient(x + max - FADE_W, 0f, x + max, 0f, 0, BLACK, Shader.TileMode.CLAMP)
        canvas.drawRect(x + max - FADE_W, top, x + max, bottom, fadePaint)
        if (scroll > 0f) {
            fadePaint.shader = LinearGradient(x, 0f, x + FADE_W * 0.6f, 0f, BLACK, 0, Shader.TileMode.CLAMP)
            canvas.drawRect(x, top, x + FADE_W * 0.6f, bottom, fadePaint)
        }
        canvas.restoreToCount(layer)
        return max
    }

    private val fadePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
    }

    // ---- glow -----------------------------------------------------------------------

    /**
     * A soft radial glow of [color] centred at [cx], [cy], [radius] wide, [strength] its
     * alpha at the centre. Several gradient stops rather than two, so it falls off like
     * light rather than like a cone: a two-stop radial shows a visible ring at its edge on
     * an OLED, where the dark around it is truly black.
     */
    fun glow(canvas: Canvas, cx: Float, cy: Float, radius: Float, color: Int, strength: Float, paint: Paint) {
        if (radius <= 0f || strength <= 0f) return
        val a = (strength.coerceIn(0f, 1f) * 255f)
        val c = color and RGB
        fun at(k: Float) = c or ((a * k).toInt().coerceIn(0, 255) shl 24)
        paint.shader = RadialGradient(
            cx, cy, radius,
            intArrayOf(at(1f), at(0.72f), at(0.38f), at(0.13f), at(0f)),
            floatArrayOf(0f, 0.25f, 0.5f, 0.75f, 1f),
            Shader.TileMode.CLAMP,
        )
        paint.style = Paint.Style.FILL
        canvas.drawCircle(cx, cy, radius, paint)
        paint.shader = null
    }

    // ---- the spinner ----------------------------------------------------------------

    /** A small open ring turning once a second: "still working it out". */
    fun spinner(canvas: Canvas, cx: Float, cy: Float, r: Float, frameMs: Long, color: Int, paint: Paint) {
        val turn = (frameMs % SPIN_MS) / SPIN_MS.toFloat() * 360f
        paint.shader = null
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = r * 0.28f
        paint.strokeCap = Paint.Cap.ROUND
        paint.color = color
        arc.set(cx - r, cy - r, cx + r, cy + r)
        canvas.drawArc(arc, turn, 280f, false, paint)
        paint.style = Paint.Style.FILL
    }

    private const val SPIN_MS = 1000L
    private val arc = RectF()

    // ---- type -----------------------------------------------------------------------

    /** [face] at [weight] on [paint]: the variable axis cleared first (see PanelType.weigh). */
    fun weigh(paint: Paint, face: Typeface, weight: Int) =
        PanelType.weigh(paint, face, "'wght' $weight")

    /** The height of a capital in [paint], from its size: Outfit's cap height is 0.7 em. */
    fun capHeight(paint: Paint): Float = paint.textSize * CAP

    const val CAP = 0.70f
    const val WHITE = 0xFFFFFFFF.toInt()
    const val BLACK = 0xFF000000.toInt()
    const val RGB = 0x00FFFFFF

    /** [color] with its alpha replaced by [alpha] 0..255. */
    fun alpha(color: Int, alpha: Int): Int = (color and RGB) or (alpha.coerceIn(0, 255) shl 24)

    /** [color] mixed toward [to] by [t]. */
    fun mix(color: Int, to: Int, t: Float): Int {
        val u = t.coerceIn(0f, 1f)
        fun ch(s: Int) = (((color shr s) and 0xFF) + (((to shr s) and 0xFF) - ((color shr s) and 0xFF)) * u).toInt() and 0xFF
        return (ch(24) shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }
}
