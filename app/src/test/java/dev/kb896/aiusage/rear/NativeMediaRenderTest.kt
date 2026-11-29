package dev.kb896.aiusage.rear

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.test.core.app.ApplicationProvider
import dev.kb896.aiusage.data.PanelTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The native music page at the panel's size, against the Spotify reference. See PanelRender. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NativeMediaRenderTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private fun painter() = NativeMediaPainter(PanelType.of(context.resources, PanelTheme.GLASS))

    /** A cover: a dark ground with a green shape on it, as most covers are a thing on a ground. */
    private fun cover(ground: Int, thing: Int): Bitmap {
        val b = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, 0f, 300f, 300f, ground, 0xFF000000.toInt(), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, 300f, 300f, p)
        p.shader = RadialGradient(170f, 140f, 110f, thing, thing and 0x00FFFFFF, Shader.TileMode.CLAMP)
        c.drawCircle(170f, 140f, 110f, p)
        return b
    }

    private val green = NativeMediaPainter.Track("Xiaomi", "See Through The Noise", true, cover(0xFF102018.toInt(), 0xFF2FBF71.toInt()), "a", 0.34f)

    @Test fun `playing, with a cover`() {
        val p = painter()
        var hits: NativeMediaPainter.Hits? = null
        PanelRender.render("media-native-playing") { c -> hits = p.draw(c, green, 10_000L, "08:16") }
        assertEquals(3, hits!!.centres.size)
        // The buttons are right of the cameras, in order.
        assertTrue(hits!!.centres[0] > dev.kb896.aiusage.Panel.CUTOUT_RIGHT)
        assertTrue(hits!!.centres[0] < hits!!.centres[1] && hits!!.centres[1] < hits!!.centres[2])
    }

    @Test fun `paused, the light lower and the glyph a triangle`() {
        val p = painter()
        p.draw(Canvas(Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)), green, 10_000L, "08:16")
        PanelRender.render("media-native-paused") { c -> p.draw(c, green.copy(playing = false), 12_000L, "08:16") }
        assertFalse(p.animating)
    }

    @Test fun `a long title glides instead of being cut, and no cover gets a tile of its own`() {
        val p = painter()
        val long = NativeMediaPainter.Track("A Very Long Title That Will Never Fit On One Line (Extended Remix)", "Somebody feat. Somebody Else", true, null, "none", null)
        p.draw(Canvas(Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)), long, 0L, "21:05")
        PanelRender.render("media-native-long-noart") { c -> p.draw(c, long, 4_000L, "21:05") }
        assertTrue(p.animating)
    }

    @Test fun `the other backgrounds - the cover blurred, and black, with square corners and no pill`() {
        val blur = painter().apply { background = dev.kb896.aiusage.widget.NativeLook.MEDIA_BLUR }
        PanelRender.render("media-native-blur") { c -> blur.draw(c, green, 10_000L, "08:16") }
        val black = painter().apply { background = dev.kb896.aiusage.widget.NativeLook.MEDIA_BLACK; tileRadius = 13f; timePill = false }
        PanelRender.render("media-native-black") { c -> black.draw(c, green, 10_000L, "08:16") }
    }

    @Test fun `a new track crosses over from the last`() {
        val p = painter()
        p.draw(Canvas(Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)), green, 10_000L, "08:16")
        val red = NativeMediaPainter.Track("Red Thing", "Another Artist", true, cover(0xFF200808.toInt(), 0xFFE0453A.toInt()), "b", 0.1f)
        p.draw(Canvas(Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)), red, 10_016L, "08:16")
        PanelRender.render("media-native-crossfade") { c -> p.draw(c, red, 10_180L, "08:16", pressed = 1, press = 1f) }
        assertTrue(p.animating)
        PanelRender.render("media-native-red") { c -> p.draw(c, red, 12_000L, "08:16") }
    }
}
