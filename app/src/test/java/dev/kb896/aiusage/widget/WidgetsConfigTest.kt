package dev.kb896.aiusage.widget

import dev.kb896.aiusage.data.PanelConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetsConfigTest {

    /** What a build before widgets wrote: no "widgets" key at all. */
    private val before = """{"theme":"GLASS","showMedia":true,"showWeatherLine":false,"clockFace":"analog"}"""

    @Test fun `a config saved before widgets loads, with nothing changed and no widgets stored`() {
        val c = PanelConfig.decode(before)
        assertNull(c.widgets)
        assertEquals("analog", c.clockFace)
        assertTrue(c.showMedia)
    }

    @Test fun `it reads as the three built-ins, and their own switches still decide whether they show`() {
        val c = PanelConfig.decode(before)
        val w = c.widgetsResolved
        assertEquals(listOf(LegacyWidgets.CLOCK, LegacyWidgets.WEATHER, LegacyWidgets.MEDIA), w.instances.map { it.type })
        assertEquals(WidgetPage.MEDIA, w.instances.single { it.type == LegacyWidgets.MEDIA }.page)
        // The weather line was off before and is still off: the migration switched nothing.
        assertEquals(false, c.showWeatherLine)
    }

    @Test fun `the first edit writes the migrated block, and it survives a round trip`() {
        val c = PanelConfig.decode(before).withWidgets {
            it.copy(instances = it.instances + WidgetInstance("glow-1", "clock.glow", settings = mapOf("seconds" to "true"), frame = NormRect(0.1f, 0.1f, 0.6f, 0.9f)))
        }
        val again = PanelConfig.decode(PanelConfig.encode(c))
        assertEquals(c.widgets, again.widgets)
        assertEquals(4, again.widgetsResolved.instances.size)
        assertEquals("true", again.widgetsResolved.instances.last().settings["seconds"])
    }

    @Test fun `a widget type and keys from a newer build are kept through this one`() {
        val raw = PanelConfig.encode(PanelConfig(widgets = WidgetsConfig(instances = listOf(WidgetInstance("x-1", "from.the.future", settings = mapOf("new" to "1"))))))
            .replace("\"x-1\"", "\"x-1\",\"unknownField\":7")
        val c = PanelConfig.decode(raw)
        val x = c.widgetsResolved.instances.single { it.uid == "x-1" }
        assertEquals("from.the.future", x.type)
        assertEquals("1", x.settings["new"])
    }

    @Test fun `resolving is idempotent`() {
        val once = WidgetMigration.resolve(null)
        assertEquals(once, WidgetMigration.resolve(once))
        val custom = WidgetMigration.resolve(WidgetsConfig(instances = listOf(WidgetInstance("a-1", "a"))))
        assertEquals(custom, WidgetMigration.resolve(custom))
    }

    @Test fun `a stored block is repaired - a lost built-in comes back, a duplicate uid goes, a wild rect is brought inside`() {
        val stored = WidgetsConfig(
            instances = listOf(
                WidgetInstance(WidgetMigration.CLOCK_UID, LegacyWidgets.CLOCK, frame = NormRect(-0.5f, 0.2f, 0.3f, 2f)),
                WidgetInstance("a-1", "a"),
                WidgetInstance("a-1", "b"),
            ),
        )
        val r = WidgetMigration.resolve(stored)
        assertEquals(1, r.instances.count { it.uid == "a-1" })
        assertEquals("a", r.instances.single { it.uid == "a-1" }.type)
        assertTrue(r.instances.any { it.uid == WidgetMigration.WEATHER_UID })
        assertTrue(r.instances.any { it.uid == WidgetMigration.MEDIA_UID })
        val f = r.instances.single { it.uid == WidgetMigration.CLOCK_UID }.frame!!
        assertTrue(f.l >= 0f && f.t >= 0f && f.r <= 1f && f.b <= 1f)
    }

    @Test fun `a sane rect keeps its size where it can and never shrinks below the minimum`() {
        val r = NormRect(0.9f, 0.9f, 1.3f, 1.2f).sane()
        assertEquals(0.4f, r.width, 1e-5f)
        assertEquals(1f, r.r, 1e-5f)
        val tiny = NormRect(0.5f, 0.5f, 0.5f, 0.5f).sane()
        assertEquals(NormRect.MIN_SIDE, tiny.width, 1e-5f)
    }

    @Test fun `new uids are unique and readable`() {
        assertEquals("glow-1", WidgetMigration.newUid("clock.glow", emptyList()))
        assertEquals("glow-3", WidgetMigration.newUid("clock.glow", listOf("glow-1", "glow-2")))
    }

    @Test fun `integration prefs default to on, not over the music`() {
        val p = WidgetsConfig().prefs("maps.navigation")
        assertTrue(p.enabled)
        assertEquals(false, p.overMedia)
        val edited = WidgetsConfig().withPrefs("maps.navigation") { it.copy(overMedia = true) }
        assertTrue(edited.prefs("maps.navigation").overMedia)
    }
}
