package dev.kb896.aiusage.rear

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtPaletteTest {

    private fun hue(c: Int) = ArtPalette.hsv(c)[0]

    private fun cover(vararg parts: Pair<Int, Int>): IntArray = parts.flatMap { (colour, n) -> List(n) { colour } }.toIntArray()

    @Test fun `a green thing on black is green, not the muddy average`() {
        val px = cover(0xFF000000.toInt() to 300, 0xFF2FBF71.toInt() to 60, 0xFF1A1A1A.toInt() to 216)
        val g = ArtPalette.glow(px)
        assertTrue("hue ${hue(g)}", hue(g) in 130f..165f)
    }

    @Test fun `the most present vivid colour wins over a larger pale one`() {
        val px = cover(0xFFD8CFC4.toInt() to 400, 0xFFE0453A.toInt() to 80)
        assertTrue(hue(ArtPalette.glow(px)) < 15f || hue(ArtPalette.glow(px)) > 345f)
    }

    @Test fun `a black-and-white cover glows a quiet neutral`() {
        val px = cover(0xFF000000.toInt() to 200, 0xFFFFFFFF.toInt() to 200, 0xFF808080.toInt() to 100)
        assertNull(ArtPalette.dominant(px))
        assertEquals(ArtPalette.NEUTRAL, ArtPalette.glow(px))
    }

    @Test fun `a nearly black navy still gives a light, and a neon one is calmed`() {
        val navy = ArtPalette.glow(cover(0xFF0A0F2E.toInt() to 400))
        assertTrue(ArtPalette.hsv(navy)[2] >= 0.54f)
        val neon = ArtPalette.glow(cover(0xFFEFFF00.toInt() to 400))
        assertTrue(ArtPalette.hsv(neon)[1] <= 0.86f && ArtPalette.hsv(neon)[2] <= 0.83f)
    }

    @Test fun `transparent pixels do not vote`() {
        val px = cover(0x002FBF71 to 400, 0xFF3060E0.toInt() to 40)
        assertTrue(hue(ArtPalette.glow(px)) in 210f..235f)
    }

    @Test fun `hsv round trips`() {
        for (c in listOf(0xFF2FBF71.toInt(), 0xFFE0453A.toInt(), 0xFF3060E0.toInt())) {
            val h = ArtPalette.hsv(c)
            val back = ArtPalette.fromHsv(h[0], h[1], h[2])
            for (s in listOf(16, 8, 0)) assertTrue(kotlin.math.abs(((c shr s) and 0xFF) - ((back shr s) and 0xFF)) <= 2)
        }
    }
}
