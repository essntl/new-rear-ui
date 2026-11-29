package dev.kb896.aiusage.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The integration base, held to it with the example from docs/WIDGETS.md — the same code,
 * so the example in the guide is known to compile and to work.
 */
class NotificationIntegrationTest {

    /** docs/WIDGETS.md, "A minimal integration". */
    class FoodDelivery : NotificationIntegration<FoodDelivery.State>() {
        data class State(val minutes: Int?, val status: String)

        override val id = "example.food"
        override val displayName = "Food delivery"
        override val match = NotificationMatch(packages = setOf("com.example.food"))
        override val options = listOf(WidgetOption.Toggle("bar", "Show progress", default = true))

        override fun parse(n: NotificationSnapshot, settings: WidgetSettings): State? {
            if (n.title.isBlank()) return null
            val minutes = Regex("""(\d+)\s*min""").find(n.lines.joinToString(" "))?.groupValues?.get(1)?.toInt()
            return State(minutes, n.title)
        }

        override fun card(state: State, n: NotificationSnapshot, settings: WidgetSettings) = LiveCard(
            source = id,
            big = state.minutes?.toString() ?: "Soon",
            unit = if (state.minutes != null) "min" else "",
            headline = state.status,
            busy = state.minutes == null,
            progress = if (settings.bool("bar") && n.progressMax > 0) n.progress.toFloat() / n.progressMax else -1f,
        )
    }

    private val food = FoodDelivery()
    private val order = NotificationSnapshot(
        pkg = "com.example.food", title = "Your order is on its way", text = "Arriving in 12 min",
        progress = 3, progressMax = 4,
    )

    @Test fun `a matching notification becomes its card`() {
        val card = food.read(order)!!
        assertEquals("12", card.big)
        assertEquals("min", card.unit)
        assertEquals("Your order is on its way", card.headline)
        assertEquals(0.75f, card.progress, 1e-5f)
        assertFalse(card.busy)
    }

    @Test fun `its settings reach the card`() {
        assertEquals(-1f, food.read(order, mapOf("bar" to "false"))!!.progress, 0f)
    }

    @Test fun `what it cannot read yet is shown as still working it out`() {
        val card = food.read(order.copy(text = "Preparing your food"))!!
        assertEquals("Soon", card.big)
        assertTrue(card.busy)
    }

    @Test fun `another app's notification, or one that can be swiped away, is not its business`() {
        assertNull(food.read(order.copy(pkg = "com.other")))
        assertNull(food.read(order.copy(ongoing = false)))
        assertNull(food.read(order.copy(title = "")))
    }

    @Test fun `a parser that throws is a notification it cannot read, not a crash in the relay`() {
        val broken = object : NotificationIntegration<Int>() {
            override val id = "broken"
            override val displayName = "Broken"
            override val match = NotificationMatch(setOf("com.example.food"))
            override fun parse(n: NotificationSnapshot, settings: WidgetSettings): Int = error("boom")
            override fun card(state: Int, n: NotificationSnapshot, settings: WidgetSettings) = LiveCard(id, "$state")
        }
        assertNull(broken.read(order))
    }

    @Test fun `matching by channel and category narrows it, and an empty set means any`() {
        val m = NotificationMatch(setOf("p"), channels = setOf("nav"), categories = setOf("navigation"))
        assertTrue(m.matches(NotificationSnapshot("p", channelId = "nav", category = "navigation")))
        assertFalse(m.matches(NotificationSnapshot("p", channelId = "promo", category = "navigation")))
        assertFalse(m.matches(NotificationSnapshot("p", channelId = "nav", category = "promo")))
        assertTrue(NotificationMatch(setOf("p"), ongoingOnly = false).matches(NotificationSnapshot("p", ongoing = false)))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `an integration must name its apps`() {
        NotificationMatch(emptySet())
    }

    @Test fun `the registry skips a switched-off integration, and the user's over-music raises the card`() {
        val list = listOf(food)
        val on = WidgetsConfig()
        assertEquals(LivePriority.OVER_CLOCK, IntegrationRegistry.read(order, on, list)!!.priority)
        assertNull(IntegrationRegistry.read(order, on.withPrefs(food.id) { it.copy(enabled = false) }, list))
        assertEquals(LivePriority.OVER_MEDIA, IntegrationRegistry.read(order, on.withPrefs(food.id) { it.copy(overMedia = true) }, list)!!.priority)
        assertTrue(IntegrationRegistry.wants("com.example.food", list))
        assertFalse(IntegrationRegistry.wants("com.other", list))
    }

    @Test fun `a card crosses to the panel and back intact, and garbage reads as no card`() {
        val card = food.read(order)!!
        assertEquals(card, LiveCard.decode(card.encode()))
        assertNull(LiveCard.decode("not json"))
        assertNull(LiveCard.decode(""))
        assertNotNull(LiveCard.decode("""{"source":"x","big":"1","fromTheFuture":true}"""))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `two integrations may not share an id`() {
        IntegrationRegistry.checked(listOf(FoodDelivery(), FoodDelivery()))
    }

    @Test fun `who takes the front`() {
        val clock = LiveArbiter.Showing.CLOCK
        val media = LiveArbiter.Showing.MEDIA
        val other = LiveArbiter.Showing.OTHER
        assertTrue(LiveArbiter.takesFront(LivePriority.OVER_CLOCK, clock, dismissed = false, busy = false))
        assertFalse(LiveArbiter.takesFront(LivePriority.OVER_CLOCK, media, dismissed = false, busy = false))
        assertTrue(LiveArbiter.takesFront(LivePriority.OVER_MEDIA, media, dismissed = false, busy = false))
        assertFalse(LiveArbiter.takesFront(LivePriority.OVER_MEDIA, other, dismissed = false, busy = false))
        assertFalse(LiveArbiter.takesFront(LivePriority.QUIET, clock, dismissed = false, busy = false))
        // Put away by hand, or the panel taken by something else: it waits.
        assertFalse(LiveArbiter.takesFront(LivePriority.OVER_MEDIA, clock, dismissed = true, busy = false))
        assertFalse(LiveArbiter.takesFront(LivePriority.OVER_MEDIA, clock, dismissed = false, busy = true))
    }
}
