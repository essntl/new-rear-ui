package dev.kb896.aiusage.widget

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import dev.kb896.aiusage.rear.NativeKit
import java.util.Calendar
import java.util.Locale

/**
 * HOURS OVER MINUTES (the reference's fish clock): two pairs of tall, light figures stacked,
 * the hours in white and the minutes in one accent, a small date under them — and, if one is
 * chosen, a picture beside them on the black, the way the reference sets its fish.
 *
 * The figures are fitted to the room: as tall as two rows and the date allow, and no wider
 * than the column they have. The picture is drawn whole (fitted, not cropped), on the side
 * away from the figures, so a cut-out subject on black sits on the panel's own black.
 */
class StackedClockWidget : RearWidget() {
    override val id = ID
    override val displayName = "Stacked clock"
    override val description = "Hours over minutes, one accent, an optional picture beside it"
    override val sizes = listOf(WidgetSize(0.92f, 0.86f), WidgetSize(0.34f, 0.86f))
    override val options = listOf(
        WidgetOption.Colour("accent", "Minutes colour", default = ACCENT),
        WidgetOption.Toggle("follow", "Use the panel's accent", default = false, summary = "The minutes in the accent chosen under Look"),
        WidgetOption.Toggle("date", "Date", default = true),
        WidgetOption.Image("image", "Picture", summary = "A picture beside the time, like a wallpaper subject"),
        WidgetOption.Choice(
            "side", "Time on the",
            listOf(WidgetOption.Choice.Item("right", "Right"), WidgetOption.Choice.Item("left", "Left")),
            default = "right",
        ),
    )

    private val text = Paint(Paint.ANTI_ALIAS_FLAG)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val cal: Calendar = Calendar.getInstance()
    private val rect = RectF()

    /** The picture, kept by path: decoded once, not every frame. */
    private var picturePath: String? = null
    private var picture: Bitmap? = null

    override fun onDetach() {
        // Let the picture go with the page; it is decoded again when the page comes back.
        picture = null
        picturePath = null
    }

    override fun draw(canvas: Canvas, frame: WidgetFrame) {
        val b = frame.bounds
        val s = frame.settings
        val pic = pictureFor(s.image("image"))
        val timeRight = s.choice("side") == "right"
        // The figures' column: all of it with no picture; a third of it beside one.
        val column = if (pic == null) RectF(b) else {
            val w = minOf(b.width() * 0.36f, b.height() * 0.62f)
            if (timeRight) RectF(b.right - w, b.top, b.right, b.bottom) else RectF(b.left, b.top, b.left + w, b.bottom)
        }
        if (pic != null) {
            val room = if (timeRight) RectF(b.left, b.top, column.left - GAP, b.bottom) else RectF(column.right + GAP, b.top, b.right, b.bottom)
            val k = minOf(room.width() / pic.width, room.height() / pic.height)
            val w = pic.width * k; val h = pic.height * k
            rect.set(room.centerX() - w / 2f, room.centerY() - h / 2f, room.centerX() + w / 2f, room.centerY() + h / 2f)
            paint.alpha = (255 * (1f - 0.7f * frame.style.dim)).toInt()
            canvas.drawBitmap(pic, null, rect, paint)
        }

        cal.timeInMillis = frame.wallMs
        val hour = if (frame.inputs.is24Hour) cal.get(Calendar.HOUR_OF_DAY) else (cal.get(Calendar.HOUR) + 11) % 12 + 1
        val hh = "%02d".format(hour)
        val mm = "%02d".format(cal.get(Calendar.MINUTE))
        val date = if (s.bool("date")) dateOf(cal) else null

        // Fitted: two rows of figures at ROW of their size apart, the date under them.
        NativeKit.weigh(text, frame.style.face, 300)
        text.textAlign = Paint.Align.CENTER
        text.textSize = 100f
        val widest = maxOf(text.measureText(hh), text.measureText(mm), text.measureText("00"))
        // The block, per unit of text size: two caps, the gap between them, and the date's line.
        val perUnit = NativeKit.CAP * (1f + ROW) + (if (date != null) DATE_SHARE * 1.6f else 0f)
        val size = minOf(column.height() * 0.92f / perUnit, column.width() * 0.96f / (widest / 100f))
        text.textSize = size
        val cap = size * NativeKit.CAP
        val gap = cap * (ROW - 1f)
        val dateSize = size * DATE_SHARE
        val block = cap * 2f + gap + (if (date != null) dateSize * 1.6f else 0f)
        val top = column.centerY() - block / 2f
        val cx = column.centerX()

        text.color = NativeKit.alpha(NativeKit.WHITE, 0xF2)
        canvas.drawText(hh, cx, top + cap, text)
        text.color = if (s.bool("follow")) frame.style.accent else s.colour("accent")
        canvas.drawText(mm, cx, top + cap * 2f + gap, text)
        if (date != null) {
            NativeKit.weigh(text, frame.style.face, 500)
            text.textSize = dateSize
            canvas.drawText(date, cx, top + cap * 2f + gap + dateSize * 1.6f, text)
        }
    }

    private fun pictureFor(path: String?): Bitmap? {
        if (path == picturePath) return picture
        picturePath = path
        picture = path?.let { p ->
            runCatching {
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(p, o)
                var sample = 1
                while (maxOf(o.outWidth, o.outHeight) / (sample * 2) >= MAX_EDGE) sample *= 2
                BitmapFactory.decodeFile(p, BitmapFactory.Options().apply { inSampleSize = sample })
            }.getOrNull()
        }
        return picture
    }

    companion object {
        const val ID = "clock.stacked"
        /** The reference's red. */
        const val ACCENT = 0xFFE5484D.toInt()
        /** Row pitch as a share of the cap height: the two pairs close, but not touching. */
        private const val ROW = 1.28f
        /** The date's size against the figures'. */
        private const val DATE_SHARE = 0.17f
        private const val GAP = 24f
        private const val MAX_EDGE = 900

        /** "04/06": month and day as the locale orders them, digits only, as the reference has it. */
        internal fun dateOf(cal: Calendar, locale: Locale = Locale.getDefault()): String {
            val pattern = android.text.format.DateFormat.getBestDateTimePattern(locale, "MMdd")
            return java.text.SimpleDateFormat(pattern, locale).format(cal.time)
        }
    }
}
