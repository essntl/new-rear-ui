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

    @Test fun `a navigation card, drawn at the panel's size`() {
        var hits: List<RectF> = emptyList()
        val bmp = PanelRender.render("live-card-navigation") { c ->
            hits = painter.draw(
                c,
                LiveCard(source = "maps", big = "350", unit = "m", headline = "Turn left onto Karl Johans gate", secondary = "12 min · 4.2 km · 10:42", progress = 0.62f, heroMono = true),
                0f, arrow(), 0xFF1A73E8.toInt(), listOf("Exit"), 0L,
            )
        }
        assertEquals(1, hits.size)
        // Nothing under the cameras but the ground.
        assertTrue(PanelRender.lit(bmp, RectF(Panel.CUTOUT_RIGHT + 30f, 60f, Panel.CUTOUT_RIGHT + 300f, 130f)) > 20)
    }

    @Test fun `a delivery card, still working it out`() {
        PanelRender.render("live-card-delivery") { c ->
            painter.draw(
                c,
                LiveCard(source = "food", big = "Soon", headline = "Preparing your order at a restaurant with a very long name indeed", secondary = "Estimated 18:40", busy = true),
                0f, null, 0xFF00C2E8.toInt(), listOf("Call courier", "Details"), 250L,
            )
        }
        assertTrue(painter.animating)
    }
}
