package dev.kb896.aiusage.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetSettingsTest {

    private val schema = listOf(
        WidgetOption.Toggle("seconds", "Seconds", default = false),
        WidgetOption.Colour("glow", "Glow", default = 0xFF3DDC84.toInt(), dependsOn = "seconds"),
        WidgetOption.Slider("size", "Size", min = 0.5f, max = 1.5f, default = 1f),
        WidgetOption.Choice("face", "Face", listOf(WidgetOption.Choice.Item("a", "A"), WidgetOption.Choice.Item("b", "B"))),
        WidgetOption.Image("picture", "Picture"),
    )

    private fun of(vararg values: Pair<String, String>) = WidgetSettings(mapOf(*values), schema)

    @Test fun `a fresh instance reads every option's default`() {
        val s = of()
        assertFalse(s.bool("seconds"))
        assertEquals(0xFF3DDC84.toInt(), s.colour("glow"))
        assertEquals(1f, s.float("size"))
        assertEquals("a", s.choice("face"))
        assertNull(s.image("picture"))
    }

    @Test fun `stored values are read back as their types`() {
        val s = of("seconds" to "true", "glow" to "${0xFF112233.toInt()}", "size" to "1.25", "face" to "b", "picture" to "/x.png")
        assertTrue(s.bool("seconds"))
        assertEquals(0xFF112233.toInt(), s.colour("glow"))
        assertEquals(1.25f, s.float("size"))
        assertEquals("b", s.choice("face"))
        assertEquals("/x.png", s.image("picture"))
    }

    @Test fun `a value of the wrong shape, out of range or no longer offered reads as the default`() {
        val s = of("seconds" to "yes", "glow" to "green", "size" to "9", "face" to "gone")
        assertFalse(s.bool("seconds"))
        assertEquals(0xFF3DDC84.toInt(), s.colour("glow"))
        assertEquals(1.5f, s.float("size"))
        assertEquals("a", s.choice("face"))
        assertEquals(1f, of("size" to "NaN").float("size"))
    }

    @Test fun `a colour is always opaque`() {
        assertEquals(0xFF112233.toInt(), of("glow" to "${0x00112233}").colour("glow"))
    }

    @Test fun `an option shows only while the switch it depends on is on`() {
        val glow = schema[1]
        assertFalse(of().visible(glow))
        assertTrue(of("seconds" to "true").visible(glow))
        assertTrue(of().visible(schema[0]))
    }

    @Test fun `keys this build does not know survive an edit, and a reset removes the key`() {
        val s = of("from-a-newer-build" to "42")
        val edited = s.with("size", "0.75")
        assertEquals("42", edited["from-a-newer-build"])
        assertEquals("0.75", edited["size"])
        assertEquals(mapOf("from-a-newer-build" to "42"), WidgetSettings(edited, schema).reset("size"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `asking for an option the schema does not have is a programming error`() {
        of().bool("nope")
    }
}
