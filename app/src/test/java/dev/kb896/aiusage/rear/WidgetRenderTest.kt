package dev.kb896.aiusage.rear

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import androidx.test.core.app.ApplicationProvider
import dev.kb896.aiusage.data.PanelTheme
import dev.kb896.aiusage.widget.BatteryWidget
import dev.kb896.aiusage.widget.CalendarWidget
import dev.kb896.aiusage.widget.GlowClockWidget
import dev.kb896.aiusage.widget.NormRect
import dev.kb896.aiusage.widget.PanelArea
import dev.kb896.aiusage.widget.RearWidget
import dev.kb896.aiusage.widget.StackedClockWidget
import dev.kb896.aiusage.widget.WidgetFrame
import dev.kb896.aiusage.widget.WidgetInputs
import dev.kb896.aiusage.widget.WidgetSettings
import dev.kb896.aiusage.widget.WidgetStyle
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.Calendar

/** The Xiaomi-style widgets at the panel's size, against the references. See PanelRender. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WidgetRenderTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val style by lazy { WidgetStyle(PanelType.of(context.resources, PanelTheme.GLASS)) }

    /** 08:16:42 today. */
    private val wall = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 8); set(Calendar.MINUTE, 16); set(Calendar.SECOND, 42) }.timeInMillis

    private fun draw(name: String, w: RearWidget, values: Map<String, String> = emptyMap(), inputs: WidgetInputs = WidgetInputs.NONE, at: NormRect? = null) =
        PanelRender.render(name) { c ->
            val bounds = PanelArea.toPanel(at ?: NormRect.centred(w.sizes.first()), RectF())
            val frame = WidgetFrame(bounds, WidgetSettings(values, w.options), inputs, style, wall, 0L)
            // As WidgetLayer draws: the backdrop on the whole page, then the widget in its box.
            val page = RectF(0f, 0f, dev.kb896.aiusage.Panel.WIDTH.toFloat(), dev.kb896.aiusage.Panel.HEIGHT.toFloat())
            c.save(); c.clipRect(page); w.drawBackdrop(c, page, frame); c.restore()
            c.save(); c.clipRect(bounds)
            w.draw(c, frame)
            c.restore()
        }

    @Test fun `the glow clock, green and violet, with seconds`() {
        val bmp = draw("widget-glow-clock", GlowClockWidget())
        assertTrue(PanelRender.lit(bmp, RectF(400f, 100f, 800f, 470f)) > 200)
        draw("widget-glow-clock-violet", GlowClockWidget(), mapOf("glow" to "violet", "seconds" to "true"))
        draw("widget-glow-clock-disc", GlowClockWidget(), mapOf("style" to "disc"))
    }

    @Test fun `the stacked clock, alone and with a picture beside it`() {
        draw("widget-stacked-clock", StackedClockWidget())
        val fish = Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888).also { b ->
            val c = Canvas(b)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            p.shader = RadialGradient(200f, 200f, 170f, intArrayOf(0xFFFFFFFF.toInt(), 0xFFE5484D.toInt(), 0x00E5484D), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
            c.drawOval(40f, 120f, 360f, 280f, p)
        }
        val file = File(context.cacheDir, "fish.png").apply { outputStream().use { fish.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        draw("widget-stacked-clock-picture", StackedClockWidget(), mapOf("image" to file.absolutePath))
    }

    @Test fun `the battery, charging and low`() {
        draw("widget-battery-charging", BatteryWidget(), inputs = WidgetInputs(battery = WidgetInputs.Battery(68, true)))
        draw("widget-battery-low", BatteryWidget(), inputs = WidgetInputs(battery = WidgetInputs.Battery(9, false)))
    }

    @Test fun `the next event, and nothing`() {
        val begin = wall + 44 * 60_000L
        draw(
            "widget-calendar", CalendarWidget(),
            inputs = WidgetInputs(calendar = WidgetInputs.CalendarNext("Design review", begin, begin + 3_600_000L, false, "Meeting room 4, Oslo", 0xFF3D7BFF.toInt())),
            at = NormRect(0.04f, 0.29f, 0.96f, 0.71f),
        )
        draw("widget-calendar-empty", CalendarWidget(), at = NormRect(0.04f, 0.29f, 0.96f, 0.71f))
    }
}
