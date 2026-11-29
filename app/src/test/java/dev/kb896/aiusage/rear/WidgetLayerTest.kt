package dev.kb896.aiusage.rear

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Typeface
import android.os.BatteryManager
import androidx.test.core.app.ApplicationProvider
import dev.kb896.aiusage.widget.LegacyWidgets
import dev.kb896.aiusage.widget.NormRect
import dev.kb896.aiusage.widget.RearWidget
import dev.kb896.aiusage.widget.WidgetData
import dev.kb896.aiusage.widget.WidgetFrame
import dev.kb896.aiusage.widget.WidgetHost
import dev.kb896.aiusage.widget.WidgetInputs
import dev.kb896.aiusage.widget.WidgetInstance
import dev.kb896.aiusage.widget.WidgetPage
import dev.kb896.aiusage.widget.WidgetSize
import dev.kb896.aiusage.widget.WidgetStyle
import dev.kb896.aiusage.widget.WidgetsConfig
import dev.kb896.aiusage.widget.PanelArea
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WidgetLayerTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    /** A widget that keeps count of what was done to it. */
    private class Counting(override val id: String, override val needs: Set<WidgetData> = emptySet()) : RearWidget() {
        override val displayName = id
        override val sizes = listOf(WidgetSize(0.5f, 0.5f))
        var attaches = 0
        var detaches = 0
        var draws = 0
        var lastFrame: WidgetFrame? = null
        override fun onAttach(host: WidgetHost) { attaches++ }
        override fun onDetach() { detaches++ }
        override fun draw(canvas: Canvas, frame: WidgetFrame) { draws++; lastFrame = frame }
    }

    private val made = HashMap<String, Counting>()
    private var redraws = 0
    private val host = object : WidgetHost {
        override val context: Context get() = this@WidgetLayerTest.context
        override fun redraw() { redraws++ }
    }

    private fun layer() = WidgetLayer(host) { type ->
        when (type) {
            LegacyWidgets.CLOCK -> LegacyWidgets.Clock()
            "t.battery" -> Counting(type, setOf(WidgetData.BATTERY)).also { made[type] = it }
            "t.a", "t.b" -> Counting(type).also { made[type] = it }
            else -> null
        }
    }

    private val config = WidgetsConfig(
        instances = listOf(
            WidgetInstance("clock", LegacyWidgets.CLOCK, WidgetPage.CLOCK),
            WidgetInstance("a", "t.a", WidgetPage.CLOCK, frame = NormRect(0f, 0f, 0.5f, 0.5f)),
            WidgetInstance("b", "t.b", WidgetPage.MEDIA),
            WidgetInstance("future", "from.the.future", WidgetPage.CLOCK),
        ),
    )

    private val style = WidgetStyle(Typeface.DEFAULT)
    private fun draw(l: WidgetLayer, page: WidgetPage) =
        l.draw(Canvas(Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)), page, WidgetInputs.NONE, style, 0L, 0L)

    @Test fun `only the widgets of the page in view are attached, and leaving it detaches them`() {
        val l = layer()
        l.update(config)
        assertEquals(0, made["t.a"]!!.attaches)
        l.show(WidgetPage.CLOCK)
        assertEquals(1, made["t.a"]!!.attaches)
        assertEquals(0, made["t.b"]!!.attaches)
        l.show(WidgetPage.MEDIA)
        assertEquals(1, made["t.a"]!!.detaches)
        assertEquals(1, made["t.b"]!!.attaches)
        l.show(null)
        assertEquals(1, made["t.b"]!!.detaches)
    }

    @Test fun `showing the same page again does not attach twice`() {
        val l = layer()
        l.update(config)
        repeat(3) { l.show(WidgetPage.CLOCK) }
        assertEquals(1, made["t.a"]!!.attaches)
    }

    @Test fun `built-ins and unknown types are not the layer's to draw`() {
        val l = layer()
        l.update(config)
        l.show(WidgetPage.CLOCK)
        draw(l, WidgetPage.CLOCK)
        assertEquals(1, made["t.a"]!!.draws)
        assertFalse(made.containsKey(LegacyWidgets.CLOCK))
        assertTrue(l.has(WidgetPage.CLOCK))
    }

    @Test fun `a widget is drawn where its layout says, clear of the cutout`() {
        val l = layer()
        l.update(config)
        l.show(WidgetPage.CLOCK)
        draw(l, WidgetPage.CLOCK)
        val b = made["t.a"]!!.lastFrame!!.bounds
        assertEquals(PanelArea.left, b.left, 0.01f)
        assertEquals(PanelArea.left + PanelArea.width / 2f, b.right, 0.01f)
    }

    @Test fun `an instance removed from the config is detached, and one kept keeps its object`() {
        val l = layer()
        l.update(config)
        l.show(WidgetPage.CLOCK)
        val a = made["t.a"]!!
        l.update(config.copy(instances = config.instances.map { if (it.uid == "a") it.copy(settings = mapOf("k" to "v")) else it }))
        assertEquals(0, a.detaches)
        assertTrue(a === made["t.a"])
        l.update(config.copy(instances = config.instances.filter { it.uid != "a" }))
        assertEquals(1, a.detaches)
        assertFalse(l.has(WidgetPage.CLOCK))
    }

    @Test fun `the battery is listened to only while a widget that needs it is in view`() {
        val l = layer()
        l.update(WidgetsConfig(instances = listOf(WidgetInstance("bat", "t.battery", WidgetPage.CLOCK))))
        l.show(WidgetPage.CLOCK)
        context.sendStickyBroadcast(
            Intent(Intent.ACTION_BATTERY_CHANGED)
                .putExtra(BatteryManager.EXTRA_LEVEL, 42).putExtra(BatteryManager.EXTRA_SCALE, 100)
                .putExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_CHARGING),
        )
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        draw(l, WidgetPage.CLOCK)
        assertEquals(WidgetInputs.Battery(42, true), made["t.battery"]!!.lastFrame!!.inputs.battery)
        assertTrue(redraws > 0)
        l.show(null)
        val before = redraws
        context.sendBroadcast(Intent(Intent.ACTION_BATTERY_CHANGED).putExtra(BatteryManager.EXTRA_LEVEL, 10))
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        assertEquals(before, redraws)
    }
}
