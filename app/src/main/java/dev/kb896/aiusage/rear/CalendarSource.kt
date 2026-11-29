package dev.kb896.aiusage.rear

import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract
import dev.kb896.aiusage.widget.CalendarWidget
import dev.kb896.aiusage.widget.WidgetHost
import dev.kb896.aiusage.widget.WidgetInputs
import java.util.concurrent.Executors

/**
 * The next calendar event, for the widgets that show it (WidgetData.CALENDAR): read off the
 * main thread from CalendarContract's instances for the hours ahead, again whenever the
 * calendar changes and every few minutes (an event starting or ending changes what "next"
 * is with nothing in the calendar changing), and not at all while no such widget is on
 * screen. Without READ_CALENDAR it reads nothing, and the widget says there is nothing.
 */
class CalendarSource(private val host: WidgetHost) {

    @Volatile var next: WidgetInputs.CalendarNext? = null
        private set

    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor { r -> Thread(r, "calendar").apply { isDaemon = true } }
    private var running = false

    private val observer = object : ContentObserver(main) {
        override fun onChange(selfChange: Boolean) = read()
    }
    private val tick = object : Runnable {
        override fun run() { read(); main.postDelayed(this, REFRESH_MS) }
    }

    fun start() {
        if (running) return
        running = true
        runCatching { host.context.contentResolver.registerContentObserver(CalendarContract.CONTENT_URI, true, observer) }
        main.post(tick)
    }

    fun stop() {
        if (!running) return
        running = false
        runCatching { host.context.contentResolver.unregisterContentObserver(observer) }
        main.removeCallbacks(tick)
        next = null
    }

    private fun read() {
        if (!running) return
        io.execute {
            val found = runCatching { query() }.getOrNull()
            if (found != next) { next = found; host.redraw() }
        }
    }

    private fun query(): WidgetInputs.CalendarNext? {
        val ctx = host.context
        if (ctx.checkSelfPermission(android.Manifest.permission.READ_CALENDAR) != android.content.pm.PackageManager.PERMISSION_GRANTED) return null
        val now = System.currentTimeMillis()
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            android.content.ContentUris.appendId(it, now - LOOK_BACK_MS)
            android.content.ContentUris.appendId(it, now + LOOK_AHEAD_MS)
        }.build()
        val cols = arrayOf(
            CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY, CalendarContract.Instances.EVENT_LOCATION, CalendarContract.Instances.DISPLAY_COLOR,
        )
        val where = "${CalendarContract.Instances.VISIBLE} = 1 AND ${CalendarContract.Instances.SELF_ATTENDEE_STATUS} != ${CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED}"
        val events = ArrayList<WidgetInputs.CalendarNext>()
        ctx.contentResolver.query(uri, cols, where, null, "${CalendarContract.Instances.BEGIN} ASC")?.use { c ->
            while (c.moveToNext() && events.size < 50) {
                events += WidgetInputs.CalendarNext(
                    title = c.getString(0).orEmpty(), beginMs = c.getLong(1), endMs = c.getLong(2),
                    allDay = c.getInt(3) != 0, location = c.getString(4).orEmpty(), color = c.getInt(5),
                )
            }
        }
        return CalendarWidget.pick(events, now)
    }

    private companion object {
        const val REFRESH_MS = 5 * 60_000L
        const val LOOK_BACK_MS = 12 * 3_600_000L
        const val LOOK_AHEAD_MS = 24 * 3_600_000L
    }
}
