package dev.kb896.aiusage.widget

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import dev.kb896.aiusage.rear.NativeKit
import java.util.Calendar

/**
 * THE NEXT THING IN THE CALENDAR: when (or "Now"), what, and where, on a quiet card with a
 * bar in the event's own colour down its left edge. Under way, the time left; nothing else
 * today, says so rather than showing an empty card.
 *
 * Reads the calendar through the host (WidgetData.CALENDAR, CalendarSource), which queries
 * only while this widget is on screen. Needs READ_CALENDAR, asked for from its settings.
 */
class CalendarWidget : RearWidget() {
    override val id = ID
    override val displayName = "Next event"
    override val description = "Your next calendar event, and where"
    override val sizes = listOf(WidgetSize(0.92f, 0.42f), WidgetSize(0.6f, 0.4f))
    override val needs = setOf(WidgetData.CALENDAR)
    override val options = listOf(
        WidgetOption.Permission("permission", "Calendar access", android.Manifest.permission.READ_CALENDAR, summary = "Needed to read your next event"),
        WidgetOption.Toggle("location", "Location", default = true),
    )

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val cal = Calendar.getInstance()

    override fun draw(canvas: Canvas, frame: WidgetFrame) {
        val b = frame.bounds
        val e = frame.inputs.calendar
        // Straight on the page's ground, as the other native surfaces are: no box round it,
        // which made both the event and its absence read as a placeholder.
        val unit = minOf(b.height() / 3.6f, b.width() / 9f)

        if (e == null) {
            // Calm and intentional: a small calendar, and a sentence, quiet.
            val s = unit * 0.9f
            val cy = b.centerY()
            val x = b.left + unit * 0.2f
            calendarIcon(canvas, x, cy - s / 2f, s, NativeKit.alpha(NativeKit.WHITE, 0x8C))
            NativeKit.weigh(text, frame.style.face, 500)
            text.textSize = unit * 0.62f
            text.color = NativeKit.alpha(NativeKit.WHITE, 0x99)
            NativeKit.fadeText(canvas, "No more events today", x + s + unit * 0.45f, cy + NativeKit.capHeight(text) / 2f, b.right - (x + s + unit * 0.45f), text)
            return
        }
        val color = if (e.color != 0) e.color or (0xFF shl 24) else frame.style.accent
        val whenLine = whenOf(e, frame.wallMs, frame.inputs.is24Hour)
        val place = e.location.takeIf { frame.settings.bool("location") && it.isNotBlank() }

        // The block: the time, the title, the place; the bar beside it as tall as it is.
        val timeSize = unit * 0.62f
        val titleSize = unit * 1.0f
        val placeSize = unit * 0.6f
        val block = timeSize * NativeKit.CAP + unit * 1.3f + (if (place != null) unit * 1.0f else 0f)
        val top = b.centerY() - block / 2f
        rect.set(b.left + unit * 0.1f, top - unit * 0.12f, b.left + unit * 0.1f + BAR_W, top + block + unit * 0.2f)
        paint.style = Paint.Style.FILL
        paint.color = color
        canvas.drawRoundRect(rect, BAR_W / 2f, BAR_W / 2f, paint)
        val left = rect.right + unit * 0.45f
        val max = b.right - left

        NativeKit.weigh(text, frame.style.face, 560)
        text.textSize = timeSize
        text.color = NativeKit.mix(color, NativeKit.WHITE, 0.3f)
        var y = top + timeSize * NativeKit.CAP
        NativeKit.fadeText(canvas, whenLine, left, y, max, text)
        NativeKit.weigh(text, frame.style.face, 600)
        text.textSize = titleSize
        text.color = NativeKit.WHITE
        y += unit * 1.3f
        NativeKit.fadeText(canvas, e.title.ifBlank { "(No title)" }, left, y, max, text)
        if (place != null) {
            NativeKit.weigh(text, frame.style.face, 450)
            text.textSize = placeSize
            text.color = NativeKit.alpha(NativeKit.WHITE, 0x99)
            y += unit * 1.0f
            NativeKit.fadeText(canvas, place, left, y, max, text)
        }
    }

    /** A small calendar: an outlined page with its two rings and the line under its head. */
    private fun calendarIcon(canvas: Canvas, x: Float, y: Float, s: Float, ink: Int) {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = s * 0.08f
        paint.strokeCap = Paint.Cap.ROUND
        paint.color = ink
        rect.set(x, y + s * 0.12f, x + s, y + s)
        canvas.drawRoundRect(rect, s * 0.18f, s * 0.18f, paint)
        canvas.drawLine(x, y + s * 0.38f, x + s, y + s * 0.38f, paint)
        canvas.drawLine(x + s * 0.3f, y, x + s * 0.3f, y + s * 0.22f, paint)
        canvas.drawLine(x + s * 0.7f, y, x + s * 0.7f, y + s * 0.22f, paint)
        paint.style = Paint.Style.FILL
    }

    /** "Now · 25 min left", "14:00 – 15:00", "Tomorrow 09:30", "All day". */
    internal fun whenOf(e: WidgetInputs.CalendarNext, nowMs: Long, h24: Boolean): String = Companion.whenOf(e, nowMs, h24, cal)

    companion object {
        const val ID = "calendar.next"
        private const val BAR_W = 7f

        internal fun whenOf(e: WidgetInputs.CalendarNext, nowMs: Long, h24: Boolean, cal: Calendar = Calendar.getInstance()): String {
            if (e.allDay) return "All day"
            if (nowMs >= e.beginMs && nowMs < e.endMs) {
                val left = ((e.endMs - nowMs) / 60_000L).coerceAtLeast(1L)
                return "Now · " + (if (left >= 60) "${left / 60} h ${left % 60} min left" else "$left min left")
            }
            fun clock(ms: Long): String {
                cal.timeInMillis = ms
                val m = cal.get(Calendar.MINUTE)
                return if (h24) "%02d:%02d".format(cal.get(Calendar.HOUR_OF_DAY), m)
                else "%d:%02d %s".format((cal.get(Calendar.HOUR) + 11) % 12 + 1, m, if (cal.get(Calendar.AM_PM) == Calendar.AM) "AM" else "PM")
            }
            cal.timeInMillis = nowMs
            val today = cal.get(Calendar.DAY_OF_YEAR) to cal.get(Calendar.YEAR)
            cal.timeInMillis = e.beginMs
            val day = cal.get(Calendar.DAY_OF_YEAR) to cal.get(Calendar.YEAR)
            val range = clock(e.beginMs) + " – " + clock(e.endMs)
            return if (day == today) range else "Tomorrow " + clock(e.beginMs)
        }

        /**
         * Which event is "next", from what the calendar has for the hours ahead: one under way
         * first (the earliest-ending), else the soonest to start; all-day ones only if there is
         * nothing with a time; declined or ended ones never. Pure, for the test.
         */
        fun pick(events: List<WidgetInputs.CalendarNext>, nowMs: Long): WidgetInputs.CalendarNext? {
            val live = events.filter { it.endMs > nowMs }
            val timed = live.filter { !it.allDay }
            return timed.filter { it.beginMs <= nowMs }.minByOrNull { it.endMs }
                ?: timed.filter { it.beginMs > nowMs }.minByOrNull { it.beginMs }
                ?: live.firstOrNull { it.allDay }
        }
    }
}
