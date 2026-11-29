package dev.kb896.aiusage.widget

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import dev.kb896.aiusage.rear.NativeKit

/**
 * THE BATTERY, as the charging cell (ChargeOverlay) has it: a tall glass capsule filled from
 * the bottom to the level, its liquid green — amber when low, red when nearly out — with the
 * figure large beside it, a bolt when a charger is in, and a soft glow of the liquid's colour
 * behind. A calm version of the arrival the cell makes when the charger goes in.
 *
 * SIZED BY ITS BOX, everything: the cell is nearly the box's height, the figure as large as
 * the room beside it allows, the word under it a quarter of the figure — read at arm's
 * length, as the back is, whatever size the layout gives it. The cell and the figure are
 * centred in the box as one group.
 */
class BatteryWidget : RearWidget() {
    override val id = ID
    override val displayName = "Battery"
    override val description = "The level as a filling cell, with a bolt while charging"
    override val sizes = listOf(WidgetSize(0.8f, 0.62f), WidgetSize(0.5f, 0.4f))
    override val needs = setOf(WidgetData.BATTERY)
    override val options = listOf(
        WidgetOption.Toggle("glow", "Glow", default = true),
    )

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val bolt = Path()
    private val glass = Path()

    override fun draw(canvas: Canvas, frame: WidgetFrame) {
        val battery = frame.inputs.battery ?: return
        val b = frame.bounds
        val level = battery.percent.coerceIn(0, 100)
        val liquid = colourFor(level, battery.charging)
        val figure = level.toString()
        val word = if (battery.charging) (if (level >= 100) "Charged" else "Charging") else "Battery"

        // ---- the sizes, from the box ----
        val cellH = b.height() * 0.9f
        val cellW = cellH * 0.34f
        val gap = cellW * 0.3f
        NativeKit.weigh(text, frame.style.face, 500)
        text.textSize = 100f
        val per100 = text.measureText("100") / 100f + PERCENT * 1.1f
        val big = minOf(b.height() * 0.5f, (b.width() - cellW - gap) * 0.98f / per100)
        text.textSize = big
        val figureW = text.measureText(figure) + big * PERCENT * 1.1f
        val groupW = cellW + gap + maxOf(figureW, big * WORD * wordWidth(word, frame))
        val x0 = b.centerX() - minOf(groupW, b.width()) / 2f

        // ---- the glow: centred, no wider than the box, so it dies away before the clip ----
        if (frame.settings.bool("glow")) {
            NativeKit.glow(canvas, b.centerX(), b.centerY(), minOf(b.width(), b.height()) / 2f, liquid, 0.30f * (1f - frame.style.dim), paint)
        }

        // ---- the cell ----
        rect.set(x0, b.centerY() - cellH / 2f, x0 + cellW, b.centerY() + cellH / 2f)
        val radius = cellW * 0.36f
        paint.shader = null
        paint.style = Paint.Style.FILL
        paint.color = NativeKit.alpha(NativeKit.WHITE, 0x1C)
        canvas.drawRoundRect(rect, radius, radius, paint)
        val save = canvas.save()
        glass.reset()
        glass.addRoundRect(rect, radius, radius, Path.Direction.CW)
        canvas.clipPath(glass)
        val surface = rect.bottom - rect.height() * level / 100f
        paint.shader = LinearGradient(0f, surface, 0f, rect.bottom, NativeKit.mix(liquid, NativeKit.WHITE, 0.25f), liquid, Shader.TileMode.CLAMP)
        canvas.drawRect(rect.left, surface, rect.right, rect.bottom, paint)
        paint.shader = null
        canvas.restoreToCount(save)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = maxOf(2f, cellW * 0.025f)
        paint.color = NativeKit.alpha(NativeKit.WHITE, 0x40)
        canvas.drawRoundRect(rect, radius, radius, paint)
        paint.style = Paint.Style.FILL
        if (battery.charging) {
            val cx = rect.centerX(); val cy = rect.centerY(); val u = cellW * 0.30f
            bolt.reset()
            bolt.moveTo(cx + 0.25f * u, cy - 1.4f * u)
            bolt.lineTo(cx - 0.75f * u, cy + 0.15f * u)
            bolt.lineTo(cx - 0.05f * u, cy + 0.15f * u)
            bolt.lineTo(cx - 0.25f * u, cy + 1.4f * u)
            bolt.lineTo(cx + 0.75f * u, cy - 0.15f * u)
            bolt.lineTo(cx + 0.05f * u, cy - 0.15f * u)
            bolt.close()
            paint.color = NativeKit.WHITE
            canvas.drawPath(bolt, paint)
        }

        // ---- the figure, and its word under it, as one block in the middle of the height ----
        val left = rect.right + gap
        val cap = big * NativeKit.CAP
        val block = cap + big * WORD * 1.5f
        val base = b.centerY() - block / 2f + cap
        NativeKit.weigh(text, frame.style.face, 500)
        text.textSize = big
        text.textAlign = Paint.Align.LEFT
        text.color = NativeKit.WHITE
        canvas.drawText(figure, left, base, text)
        val fw = text.measureText(figure)
        text.textSize = big * PERCENT
        text.color = NativeKit.alpha(NativeKit.WHITE, 0xB3)
        canvas.drawText("%", left + fw + big * 0.04f, base, text)
        NativeKit.weigh(text, frame.style.face, 500)
        text.textSize = big * WORD
        text.color = NativeKit.alpha(NativeKit.WHITE, 0xB3)
        NativeKit.fadeText(canvas, word, left, base + big * WORD * 1.5f, b.right - left, text)
    }

    /** [word]'s width at size 1, for fitting the group. */
    private fun wordWidth(word: String, frame: WidgetFrame): Float {
        val keep = text.textSize
        NativeKit.weigh(text, frame.style.face, 500)
        text.textSize = 100f
        val w = text.measureText(word) / 100f
        text.textSize = keep
        return w
    }

    companion object {
        const val ID = "battery.cell"
        /** The "%" and the word under the figure, as shares of the figure's size. */
        private const val PERCENT = 0.36f
        private const val WORD = 0.26f

        /** The liquid: green, amber at 20 and under, red at 10 and under; green whenever charging. */
        fun colourFor(level: Int, charging: Boolean): Int = when {
            charging -> 0xFF34D399.toInt()
            level <= 10 -> 0xFFFF4D4F.toInt()
            level <= 20 -> 0xFFFFB020.toInt()
            else -> 0xFF34D399.toInt()
        }
    }
}
