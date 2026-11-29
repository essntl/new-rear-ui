package dev.kb896.aiusage.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Google Maps' navigation notification, in its two shapes and three languages.
 *
 * The fixtures are written from the classic layout's view ids (nav_title, nav_description,
 * nav_time; as GMapsParser reads them) and Maps' on-screen wording, not captured from a
 * phone: see GoogleMapsNavigation's note.
 */
class GoogleMapsNavigationTest {

    private val maps = GoogleMapsNavigation.PACKAGE

    /** The classic notification: its own layout, words by view id. */
    private fun classic(title: String, description: String, time: String, key: String = "k") = NotificationSnapshot(
        pkg = maps, key = key, category = "navigation",
        remoteById = mapOf("nav_title" to title, "nav_description" to description, "nav_time" to time),
        remoteTexts = listOf(title, description, time),
        remoteIconPath = "/data/arrow.png",
    )

    /** Android 16's live update: the plain extras. */
    private fun live(title: String, text: String, sub: String, progress: Int = 0, max: Int = 0) = NotificationSnapshot(
        pkg = maps, key = "live", category = "navigation", title = title, text = text, subText = sub,
        progress = progress, progressMax = max,
    )

    private fun read(n: NotificationSnapshot, settings: Map<String, String> = emptyMap()) =
        GoogleMapsNavigation().let { it.parse(n, WidgetSettings(settings, it.options)) }

    @Test fun `english, classic layout`() {
        val s = read(classic("350 m", "Turn left onto Karl Johans gate", "12 min · 4.2 km · 10:42 ETA"))!!
        assertEquals("350", s.distance)
        assertEquals("m", s.unit)
        assertEquals("Turn left onto Karl Johans gate", s.instruction)
        assertEquals("12 min", s.timeLeft)
        assertEquals("4.2 km", s.distanceLeft)
        assertEquals("10:42", s.eta)
        assertEquals("/data/arrow.png", s.arrow)
    }

    @Test fun `english, miles and a twelve-hour arrival`() {
        val s = read(classic("0.2 mi", "Take exit 12 toward Oakland", "1 hr 5 min · 48 mi · 3:05 PM"))!!
        assertEquals("0.2", s.distance)
        assertEquals("mi", s.unit)
        assertEquals("1 hr 5 min", s.timeLeft)
        assertEquals("3:05 PM", s.eta)
    }

    @Test fun `norwegian, decimal comma and its words`() {
        val s = read(classic("1,2 km", "Ta til høyre inn på Storgata", "1 t 5 min · 98 km · ankomst 11:47"))!!
        assertEquals("1,2", s.distance)
        assertEquals("km", s.unit)
        assertEquals("Ta til høyre inn på Storgata", s.instruction)
        assertEquals("1 t 5 min", s.timeLeft)
        assertEquals("98 km", s.distanceLeft)
        assertEquals("11:47", s.eta)
    }

    @Test fun `chinese, simplified, units translated and the morning kept`() {
        val s = read(classic("350 米", "向左转进入中山路", "12 分钟 · 4.2 公里 · 上午10:42 到达"))!!
        assertEquals("350", s.distance)
        assertEquals("m", s.unit)
        assertEquals("向左转进入中山路", s.instruction)
        assertEquals("12 分钟", s.timeLeft)
        assertEquals("4.2 公里", s.distanceLeft)
        assertEquals("上午10:42", s.eta)
    }

    @Test fun `chinese, no spaces and hours`() {
        val s = read(classic("1.5公里", "靠右行驶", "1小时5分钟 · 86公里 · 11:47"))!!
        assertEquals("1.5", s.distance)
        assertEquals("km", s.unit)
        assertEquals("1小时5分钟", s.timeLeft)
        assertEquals("11:47", s.eta)
    }

    @Test fun `the lock-screen variant joins the distance and the instruction`() {
        val n = NotificationSnapshot(
            pkg = maps, key = "k",
            remoteById = mapOf("lockscreen_directions" to "350 m · Turn right", "lockscreen_eta" to "Oslo S · 10:42"),
            remoteTexts = listOf("350 m · Turn right", "Oslo S · 10:42"),
        )
        val s = read(n)!!
        assertEquals("350", s.distance)
        assertEquals("Turn right", s.instruction)
    }

    @Test fun `android 16's live update, in the plain extras, with its own progress`() {
        val s = read(live("200 m", "Turn right onto Main St", "8 min · 2.9 km · 10:42", progress = 30, max = 100))!!
        assertEquals("200", s.distance)
        assertEquals("Turn right onto Main St", s.instruction)
        assertEquals("8 min", s.timeLeft)
        assertEquals(0.3f, s.progress!!, 1e-4f)
    }

    @Test fun `with no progress of its own, the bar comes from the distance left against the longest seen`() {
        val maps = GoogleMapsNavigation()
        fun at(km: String) = maps.parse(classic("300 m", "Go", "10 min · $km km · 10:42"), WidgetSettings(emptyMap(), maps.options))!!.progress
        assertEquals(0f, at("10")!!, 1e-4f)
        assertEquals(0.5f, at("5")!!, 1e-4f)
        assertEquals(0.8f, at("2")!!, 1e-4f)
    }

    @Test fun `rerouting has no distance yet, and the card says it is working on it`() {
        val n = classic("", "Rerouting…", "15 min · 5.0 km · 10:50").copy(remoteById = mapOf("nav_description" to "Rerouting…", "nav_time" to "15 min · 5.0 km · 10:50"))
        val s = read(n)!!
        assertTrue(s.rerouting)
        val card = GoogleMapsNavigation().read(n)!!
        assertTrue(card.busy)
        assertEquals("Rerouting…", card.headline)
    }

    @Test fun `maps' other notifications are not navigation`() {
        assertNull(read(NotificationSnapshot(pkg = maps, title = "Sharing your location", text = "With 2 people")))
        assertNull(read(NotificationSnapshot(pkg = maps, title = "Downloading offline map", text = "Oslo · 45%")))
    }

    @Test fun `the card - the turn's distance big, the rest on the quiet line, the arrow tinted`() {
        val card = GoogleMapsNavigation().read(classic("350 m", "Turn left", "12 min · 4.2 km · 10:42"))!!
        assertEquals("350", card.big)
        assertEquals("m", card.unit)
        assertEquals("Turn left", card.headline)
        assertEquals("12 min · 4.2 km · 10:42", card.secondary)
        assertTrue(card.heroMono)
        assertEquals("/data/arrow.png", card.hero)
        assertEquals(LivePriority.OVER_CLOCK, card.priority)
    }

    @Test fun `its settings take the arrival time and the bar off`() {
        val card = GoogleMapsNavigation().read(classic("350 m", "Turn left", "12 min · 4.2 km · 10:42"), mapOf("eta" to "false", "bar" to "false"))!!
        assertEquals("12 min · 4.2 km", card.secondary)
        assertEquals(-1f, card.progress, 0f)
    }

    @Test fun `it is registered, and only Maps is read`() {
        assertNotNull(IntegrationRegistry.byId(GoogleMapsNavigation.ID))
        assertTrue(IntegrationRegistry.wants(maps))
        assertTrue(IntegrationRegistry.readsLayout(maps))
        assertNull(IntegrationRegistry.read(classic("350 m", "Turn left", "12 min · 4.2 km · 10:42").copy(pkg = "com.waze"), WidgetsConfig()))
    }

    @Test fun `a summary needs a time to be one, and a distance alone is a distance`() {
        assertNull(GoogleMapsNavigation.summaryOf("Oslo · Norway"))
        assertNotNull(GoogleMapsNavigation.summaryOf("12 min · 10:42"))
        assertEquals("km" to "km", GoogleMapsNavigation.distanceOf("4 km")!!.second to "km")
        assertEquals(4200.0, GoogleMapsNavigation.metersOf("4,2 km")!!, 1e-6)
        assertEquals(1609.344, GoogleMapsNavigation.metersOf("1 mi")!!, 1e-6)
    }
}
