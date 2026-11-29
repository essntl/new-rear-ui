package dev.kb896.aiusage.rear

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.test.core.app.ApplicationProvider
import dev.kb896.aiusage.Panel
import dev.kb896.aiusage.data.PanelTheme
import dev.kb896.aiusage.widget.LiveCard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The integration card at the panel's size, as the reference's car card. See PanelRender. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LiveCardRenderTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val painter by lazy { LiveCardPainter(PanelType.of(context.resources, PanelTheme.GLASS)) }

    /** A turn arrow, black on clear, as Maps draws its large icon. */
    private fun arrow(): Bitmap {
        val b = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF000000.toInt(); style = Paint.Style.STROKE; strokeWidth = 26f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        c.drawPath(Path().apply { moveTo(96f, 176f); lineTo(96f, 92f); quadTo(96f, 60f, 64f, 60f); lineTo(40f, 60f) }, p)
        p.style = Paint.Style.FILL
        c.drawPath(Path().apply { moveTo(16f, 60f); lineTo(58f, 24f); lineTo(58f, 96f); close() }, p)
        return b
    }

    /**
     * No words in the gap between the text column and the picture: nothing there brighter
     * than the glow. The gap is HERO_GAP wide, left of the picture's box, across the text's rows.
     */
    internal fun assertGapClear(bmp: Bitmap) {
        val heroLeft = Panel.WIDTH - NativeKit.EDGE - LiveCardPainter.HERO_W
        for (y in 140 until 360 step 2) for (x in (heroLeft - LiveCardPainter.HERO_GAP + 3).toInt() until (heroLeft - 3).toInt()) {
            val c = bmp.getPixel(x.toInt(), y)
            val bright = minOf((c shr 16) and 0xFF, (c shr 8) and 0xFF, c and 0xFF)
            assertTrue("text at $x,$y", bright < 150)
        }
    }

    @Test fun `a navigation card, drawn at the panel's size`() {
        var hits: List<RectF> = emptyList()
        val bmp = PanelRender.render("live-card-navigation") { c ->
            hits = painter.draw(
                c,
                LiveCard(source = "maps", big = "350", unit = "m", headline = "Turn left onto Karl Johans gate", secondary = "12 min · 4.2 km · 10:42", progress = 0.62f, heroMono = true),
                0f, arrow(), 0xFF1A73E8.toInt(), listOf("Exit"), 0L, time = "08:16",
            )
        }
        assertEquals(1, hits.size)
        // One button, in the middle of the row.
        assertEquals((Panel.CUTOUT_RIGHT + NativeKit.CUTOUT_GAP + Panel.WIDTH - NativeKit.EDGE) / 2f, hits.single().centerX(), 0.5f)
        assertGapClear(bmp)
    }

    @Test fun `a long norwegian street wraps and fades before the arrow, never under it`() {
        val bmp = PanelRender.render("live-card-long-street") { c ->
            painter.draw(
                c,
                LiveCard(source = "maps", big = "1,2", unit = "km", headline = "Ta til venstre inn på Kronprinsesse Märthas plass mot Rådhusplassen og Aker brygge", secondary = "1 t 5 min · 98 km · ankomst 11:47 via Europavei 18", progress = 0.3f, heroMono = true),
                0f, arrow(), 0xFF1E8E3E.toInt(), listOf("Avslutt", "Demp"), 0L, time = "11:02",
            )
        }
        assertGapClear(bmp)
    }

    /** What Maps' notification becomes, through the real parser, in English and in Chinese. */
    @Test fun `google maps, read and drawn`() {
        val maps = dev.kb896.aiusage.widget.GoogleMapsNavigation()
        fun snap(t: String, d: String, s: String) = dev.kb896.aiusage.widget.NotificationSnapshot(
            pkg = dev.kb896.aiusage.widget.GoogleMapsNavigation.PACKAGE, key = "k",
            remoteById = mapOf("nav_title" to t, "nav_description" to d, "nav_time" to s),
        )
        maps.read(snap("900 m", "Go", "20 min · 10 km · 10:52"))
        val en = maps.read(snap("350 m", "Turn left onto Karl Johans gate", "12 min · 4.2 km · 10:42"))!!
        assertGapClear(PanelRender.render("live-card-maps-en") { c -> painter.draw(c, en, 0f, arrow(), 0, listOf("Exit navigation"), 0L, time = "10:30") })
        // The summary is wider than the column beside the arrow: it wraps, and fades, before it.
        val zh = maps.read(snap("350 米", "向左转进入中山路然后靠右行驶进入延安高架路", "12 分钟 · 4.2 公里 · 上午10:42 到达"))!!
        assertGapClear(PanelRender.render("live-card-maps-zh") { c -> painter.draw(c, zh, 0f, arrow(), 0, listOf("退出导航"), 0L, time = "10:30") })
        val nb = maps.read(snap("1,2 km", "Ta til høyre inn på Kronprinsesse Märthas plass", "1 t 5 min · 98 km · ankomst 11:47"))!!
        assertGapClear(PanelRender.render("live-card-maps-nb") { c -> painter.draw(c, nb, 0f, arrow(), 0, listOf("Avslutt navigering"), 0L, time = "10:30") })
    }

    @Test fun `a delivery card, still working it out`() {
        PanelRender.render("live-card-delivery") { c ->
            painter.draw(
                c,
                LiveCard(source = "food", big = "Soon", headline = "Preparing your order at a restaurant with a very long name indeed, and then some more words", secondary = "Estimated 18:40", busy = true),
                0f, null, 0xFF00C2E8.toInt(), listOf("Call courier", "Message", "Details"), 250L, time = "18:12",
            )
        }
        assertTrue(painter.animating)
    }

    @Test fun `buttons without a picture are drawn from their word, in three languages, or set as the word`() {
        assertEquals(LiveCardPainter.Glyph.CLOSE, LiveCardPainter.Glyph.of("Exit navigation"))
        assertEquals(LiveCardPainter.Glyph.CLOSE, LiveCardPainter.Glyph.of("Avslutt"))
        assertEquals(LiveCardPainter.Glyph.CLOSE, LiveCardPainter.Glyph.of("退出导航"))
        assertEquals(LiveCardPainter.Glyph.PAUSE, LiveCardPainter.Glyph.of("Mute"))
        assertEquals(LiveCardPainter.Glyph.CALL, LiveCardPainter.Glyph.of("Call courier"))
        assertNull(LiveCardPainter.Glyph.of("Details"))
    }

    @Test fun `text is wrapped at spaces and between chinese characters, the rest kept on the last line`() {
        val m = { s: String -> s.length * 10f }
        assertEquals(listOf("one two"), NativeKit.wrap("one two", 100f, 2, m))
        assertEquals(listOf("one two", "three four five six"), NativeKit.wrap("one two three four five six", 80f, 2, m))
        assertEquals(listOf("one", "two", "three"), NativeKit.wrap("one two three", 50f, 3, m))
        assertEquals(listOf("向左转进", "入中山路"), NativeKit.wrap("向左转进入中山路", 40f, 2, m))
        // A word too wide for any line keeps its line whole (it fades), it is not split.
        assertEquals(listOf("Kronprinsessegata", "1"), NativeKit.wrap("Kronprinsessegata 1", 50f, 2, m))
        assertEquals(emptyList<String>(), NativeKit.wrap("  ", 50f, 2, m))
        // A clock after a Chinese word stays with it.
        assertEquals(listOf("12 分钟 · 4.2 公里 ·", "上午10:42"), NativeKit.wrap("12 分钟 · 4.2 公里 · 上午10:42", 170f, 2, m))
        assertEquals(listOf("12 分钟 · 4.2 公里 ·", "上午10:42"), NativeKit.wrap("12 分钟 · 4.2 公里 · 上午10:42", 180f, 2, m))
    }
}
