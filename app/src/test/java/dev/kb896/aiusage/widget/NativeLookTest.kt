package dev.kb896.aiusage.widget

import dev.kb896.aiusage.data.PanelConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeLookTest {

    private val green = WidgetStyle.DEFAULT_ACCENT
    private val red = 0xFFE5484D.toInt()
    private val blue = 0xFF3D7BFF.toInt()

    @Test fun `a config from before the look keeps every surface as it was`() {
        val c = PanelConfig.decode("""{"showMedia":true,"mediaStyle":"native"}""")
        assertEquals(NativeLook(), c.look)
        assertTrue(c.look.timePill)
        assertEquals(NativeLook.MEDIA_GLOW, c.look.mediaBackground)
        assertEquals(NativeLook.CLOCK_PANEL, c.look.clockBackground)
        assertEquals(WidgetStyle.DEFAULT_RADIUS, c.look.radius)
    }

    @Test fun `the look survives a round trip, and a value from a later build reads as the default`() {
        val look = NativeLook(accentSource = NativeLook.ACCENT_MUSIC, accent = red, timePill = false, mediaBackground = NativeLook.MEDIA_BLUR, corners = NativeLook.CORNERS_ROUND)
        assertEquals(look, PanelConfig.decode(PanelConfig.encode(PanelConfig(look = look))).look)
        assertEquals(WidgetStyle.DEFAULT_RADIUS, NativeLook(corners = "wavy").radius)
        assertEquals(red or (0xFF shl 24), NativeLook.accent(NativeLook(accentSource = "from-the-future", accent = red), blue, blue))
    }

    @Test fun `the accent follows its source, and falls back to the chosen one when the source has nothing`() {
        val fixed = NativeLook(accent = red)
        assertEquals(red, NativeLook.accent(fixed, blue, green))
        assertEquals(blue, NativeLook.accent(fixed.copy(accentSource = NativeLook.ACCENT_WALLPAPER), blue, green))
        assertEquals(red, NativeLook.accent(fixed.copy(accentSource = NativeLook.ACCENT_WALLPAPER), null, green))
        assertEquals(green, NativeLook.accent(fixed.copy(accentSource = NativeLook.ACCENT_MUSIC), blue, green))
        assertEquals(red, NativeLook.accent(fixed.copy(accentSource = NativeLook.ACCENT_MUSIC), blue, null))
    }

    @Test fun `the accent is always opaque, and corners have three sizes`() {
        assertEquals(0xFF112233.toInt(), NativeLook.accent(NativeLook(accent = 0x00112233), null, null))
        val radii = listOf(NativeLook.CORNERS_SQUARE, NativeLook.CORNERS_SOFT, NativeLook.CORNERS_ROUND).map { NativeLook(corners = it).radius }
        assertEquals(radii.sorted(), radii)
    }
}
