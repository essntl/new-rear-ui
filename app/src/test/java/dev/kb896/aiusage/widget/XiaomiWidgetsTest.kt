package dev.kb896.aiusage.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class XiaomiWidgetsTest {

    private val h = 3_600_000L
    private val now = 1_800_000_000_000L
    private fun ev(title: String, begin: Long, end: Long, allDay: Boolean = false) =
        WidgetInputs.CalendarNext(title, begin, end, allDay, "", 0)

    @Test fun `the next event - one under way comes first, then the soonest, all-day only if nothing else`() {
        val past = ev("done", now - 2 * h, now - h)
        val under = ev("standup", now - 10 * 60_000L, now + 5 * 60_000L)
        val soon = ev("lunch", now + h, now + 2 * h)
        val later = ev("gym", now + 5 * h, now + 6 * h)
        val allDay = ev("birthday", now - 8 * h, now + 16 * h, allDay = true)
        assertEquals("standup", CalendarWidget.pick(listOf(past, soon, under, later, allDay), now)!!.title)
        assertEquals("lunch", CalendarWidget.pick(listOf(past, later, soon, allDay), now)!!.title)
        assertEquals("birthday", CalendarWidget.pick(listOf(past, allDay), now)!!.title)
        assertNull(CalendarWidget.pick(listOf(past), now))
    }

    @Test fun `when it is, as the card says it`() {
        assertTrue(CalendarWidget.whenOf(ev("x", now - 60_000L, now + 25 * 60_000L), now, true).startsWith("Now · 25 min"))
        assertEquals("All day", CalendarWidget.whenOf(ev("x", now, now + 24 * h, allDay = true), now, true))
        val cal = java.util.Calendar.getInstance().apply { timeInMillis = now; set(java.util.Calendar.HOUR_OF_DAY, 9); set(java.util.Calendar.MINUTE, 0) }
        val nine = cal.timeInMillis
        assertEquals("14:00 – 15:00", CalendarWidget.whenOf(ev("x", nine + 5 * h, nine + 6 * h), nine, true))
        assertEquals("2:00 PM – 3:00 PM", CalendarWidget.whenOf(ev("x", nine + 5 * h, nine + 6 * h), nine, false))
        assertTrue(CalendarWidget.whenOf(ev("x", nine + 24 * h, nine + 25 * h), nine, true).startsWith("Tomorrow"))
    }

    @Test fun `the battery's liquid is green, amber when low, red when nearly out, green while charging`() {
        assertEquals(BatteryWidget.colourFor(80, false), BatteryWidget.colourFor(15, true))
        assertTrue(BatteryWidget.colourFor(15, false) != BatteryWidget.colourFor(80, false))
        assertTrue(BatteryWidget.colourFor(5, false) != BatteryWidget.colourFor(15, false))
    }

    @Test fun `every glow on offer has a colour, and an unknown one is green`() {
        for ((id, _) in GlowClockWidget.GLOWS) assertTrue(GlowClockWidget.colourOf(id) != 0)
        assertEquals(GlowClockWidget.colourOf("green"), GlowClockWidget.colourOf("gone"))
    }

    @Test fun `the new widgets are in the registry, can be added to the clock page, and keep their option keys`() {
        val ids = WidgetRegistry.addable(WidgetPage.CLOCK).map { it.id }
        assertTrue(ids.containsAll(listOf(GlowClockWidget.ID, StackedClockWidget.ID, BatteryWidget.ID, CalendarWidget.ID)))
        assertEquals(listOf("style", "glow", "seconds"), GlowClockWidget().options.map { it.key })
        assertEquals(listOf("accent", "follow", "date", "image", "side"), StackedClockWidget().options.map { it.key })
    }
}
