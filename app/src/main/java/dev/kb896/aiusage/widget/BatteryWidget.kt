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
 */
class BatteryWidget : RearWidget() {
    override val id = ID
    override val displayName = "Battery"
    override val description = "The level as a filling cell, with a bolt while charging"
    override val sizes = listOf(WidgetSize(0.5f, 0.56f), WidgetSize(0.36f, 0.4f))
    override val needs = setOf(WidgetData.BATTERY)
    override val options = listOf(
        WidgetOption.Toggle("glow", "Glow", default = true),
    )

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val bolt = Path()

    override fun draw(canvas: Canvas, frame: WidgetFrame) {
        val battery = frame.inputs.battery ?: return
        val b = frame.bounds
        val level = battery.percent.coerceIn(0, 100)
        val liquid = colourFor(level, battery.charging)

        // The cell: a capsule a third as wide as it is tall, on the left of the widget.
        val cellH = b.height() * 0.86f
        val cellW = cellH * 0.40f
        rect.set(b.left + b.width() * 0.06f, b.centerY() - cellH / 2f, b.left + b.width() * 0.06f + cellW, b.centerY() + cellH / 2f)
        val radius = cellW * 0.34f
        // Centred in the widget and no wider than it, so it has died away before the edge it is
        // clipped at: a glow cut off square reads as a box, not as light.
        if (frame.settings.bool("glow")) NativeKit.glow(canvas, b.centerX(), b.centerY(), minOf(b.width(), b.height()) / 2f, liquid, 0.30f * (1f - frame.style.dim), paint)
        paint.shader = null
        paint.style = Paint.Style.FILL
        paint.color = NativeKit.alpha(NativeKit.WHITE, 0x1C)
        canvas.drawRoundRect(rect, radius, radius, paint)
        // The liquid, clipped to the glass, a little lighter at its surface.
        val save = canvas.save()
        val glass = Path().apply { addRoundRect(rect, radius, radius, Path.Direction.CW) }
        canvas.clipPath(glass)
        val surface = rect.bottom - rect.height() * level / 100f
        paint.shader = LinearGradient(0f, surface, 0f, rect.bottom, NativeKit.mix(liquid, NativeKit.WHITE, 0.25f), liquid, Shader.TileMode.CLAMP)
        canvas.drawRect(rect.left, surface, rect.right, rect.bottom, paint)
        paint.shader = null
        canvas.restoreToCount(save)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2f
        paint.color = NativeKit.alpha(NativeKit.WHITE, 0x40)
        canvas.drawRoundRect(rect, radius, radius, paint)
        paint.style = Paint.Style.FILL
        if (battery.charging) {
            // The bolt, white, across the middle of the glass.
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

        // The figure, beside it: the number large, "%" small, a word under it.
        val left = rect.right + b.width() * 0.08f
        val room = b.right - left
        NativeKit.weigh(text, frame.style.face, 500)
        text.textAlign = Paint.Align.LEFT
        text.textSize = minOf(b.height() * 0.42f, room / (text.measureText("100") / text.textSize + 0.45f))
        val figure = level.toString()
        val base = b.centerY() + text.textSize * NativeKit.CAP * 0.35f
        text.color = NativeKit.WHITE
        canvas.drawText(figure, left, base, text)
        val fw = text.measureText(figure)
        val big = text.textSize
        text.textSize = big * 0.38f
        text.color = NativeKit.alpha(NativeKit.WHITE, 0xB3)
        canvas.drawText("%", left + fw + big * 0.05f, base, text)
        NativeKit.weigh(text, frame.style.face, 450)
        text.textSize = big * 0.24f
        text.color = NativeKit.alpha(NativeKit.WHITE, 0x99)
        canvas.drawText(if (battery.charging) (if (level >= 100) "Charged" else "Charging") else "Battery", left, base + big * 0.42f, text)
    }

    companion object {
        const val ID = "battery.cell"

        /** The liquid: green, amber at 20 and under, red at 10 and under; green whenever charging. */
        fun colourFor(level: Int, charging: Boolean): Int = when {
            charging -> 0xFF34D399.toInt()
            level <= 10 -> 0xFFFF4D4F.toInt()
            level <= 20 -> 0xFFFFB020.toInt()
            else -> 0xFF34D399.toInt()
        }
    }
}
