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
        val radius = frame.style.radius
        // The card: a faint glass on black.
        paint.style = Paint.Style.FILL
        paint.color = NativeKit.alpha(NativeKit.WHITE, 0x14)
        canvas.drawRoundRect(b, radius, radius, paint)
        val pad = minOf(b.width(), b.height()) * 0.14f
        val left = b.left + pad + BAR_W + pad * 0.6f
        val max = b.right - pad - left
        val unit = b.height() / 4.2f

        if (e == null) {
            NativeKit.weigh(text, frame.style.face, 500)
            text.textSize = unit * 0.7f
            text.color = NativeKit.alpha(NativeKit.WHITE, 0x99)
            NativeKit.fadeText(canvas, "Nothing else today", b.left + pad, b.centerY() + text.textSize * NativeKit.CAP / 2f, b.width() - 2 * pad, text)
            return
        }
        val color = if (e.color != 0) e.color or (0xFF shl 24) else frame.style.accent
        rect.set(b.left + pad, b.top + pad, b.left + pad + BAR_W, b.bottom - pad)
        paint.color = color
        canvas.drawRoundRect(rect, BAR_W / 2f, BAR_W / 2f, paint)

        val when_ = whenOf(e, frame.wallMs, frame.inputs.is24Hour)
        NativeKit.weigh(text, frame.style.face, 500)
        text.textSize = unit * 0.62f
        text.color = NativeKit.mix(color, NativeKit.WHITE, 0.35f)
        var y = b.top + pad + text.textSize * NativeKit.CAP
        NativeKit.fadeText(canvas, when_, left, y, max, text)
        NativeKit.weigh(text, frame.style.face, 600)
        text.textSize = unit * 1.0f
        text.color = NativeKit.WHITE
        y += unit * 1.35f
        NativeKit.fadeText(canvas, e.title.ifBlank { "(No title)" }, left, y, max, text)
        if (frame.settings.bool("location") && e.location.isNotBlank()) {
            NativeKit.weigh(text, frame.style.face, 450)
            text.textSize = unit * 0.6f
            text.color = NativeKit.alpha(NativeKit.WHITE, 0x99)
            y += unit * 1.05f
            NativeKit.fadeText(canvas, e.location, left, y, max, text)
        }
    }

    /** "Now · 25 min left", "14:00 – 15:00", "Tomorrow 09:30", "All day". */
    internal fun whenOf(e: WidgetInputs.CalendarNext, nowMs: Long, h24: Boolean): String = Companion.whenOf(e, nowMs, h24, cal)

    companion object {
        const val ID = "calendar.next"
        private const val BAR_W = 6f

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
