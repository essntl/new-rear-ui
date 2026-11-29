package dev.kb896.aiusage.ui

import android.content.Context
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import androidx.test.core.app.ApplicationProvider
import dev.kb896.aiusage.data.PanelConfig
import dev.kb896.aiusage.widget.GlowClockWidget
import dev.kb896.aiusage.widget.NormRect
import dev.kb896.aiusage.widget.PanelArea
import dev.kb896.aiusage.widget.WidgetInstance
import dev.kb896.aiusage.widget.WidgetPage
import dev.kb896.aiusage.widget.WidgetsConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The editor's fingers: a tap picks, a drag moves and commits once, on the lift. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
class LayoutEditorViewTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun editor(): Pair<LayoutEditorView, MutableList<WidgetsConfig>> {
        val v = LayoutEditorView(context)
        val commits = ArrayList<WidgetsConfig>()
        v.onCommit = { commits += it }
        v.config = PanelConfig(widgets = WidgetsConfig(instances = listOf(WidgetInstance("glow-1", GlowClockWidget.ID, WidgetPage.CLOCK, frame = NormRect(0.1f, 0.1f, 0.5f, 0.5f)))))
        v.page = WidgetPage.CLOCK
        v.measure(View.MeasureSpec.makeMeasureSpec(904, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(572, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, v.measuredWidth, v.measuredHeight)
        return v to commits
    }

    private fun touch(v: View, action: Int, x: Float, y: Float) {
        val t = SystemClock.uptimeMillis()
        v.dispatchTouchEvent(MotionEvent.obtain(t, t, action, x, y, 0))
    }

    /** A point inside the widget's frame, in the view's pixels. */
    private fun inside(v: LayoutEditorView): Pair<Float, Float> {
        val sx = v.preview.width / 904f
        val sy = v.preview.height / 572f
        return (PanelArea.left + 0.3f * PanelArea.width) * sx to (PanelArea.top + 0.3f * PanelArea.height) * sy
    }

    @Test fun `a tap on a widget picks it and moves nothing`() {
        val (v, commits) = editor()
        val (x, y) = inside(v)
        touch(v, MotionEvent.ACTION_DOWN, x, y)
        touch(v, MotionEvent.ACTION_UP, x, y)
        assertEquals("glow-1", v.selected)
        assertEquals(0, commits.size)
    }

    @Test fun `a drag moves it, and the lift commits the new place once`() {
        val (v, commits) = editor()
        val (x, y) = inside(v)
        touch(v, MotionEvent.ACTION_DOWN, x, y)
        touch(v, MotionEvent.ACTION_MOVE, x + 60f, y + 30f)
        touch(v, MotionEvent.ACTION_MOVE, x + 120f, y + 40f)
        touch(v, MotionEvent.ACTION_UP, x + 120f, y + 40f)
        assertEquals(1, commits.size)
        val f = commits.single().instances.single { it.uid == "glow-1" }.frame
        assertNotNull(f)
        assert(f!!.l > 0.1f)
    }

    @Test fun `a tap on nothing lets go of the pick`() {
        val (v, _) = editor()
        val (x, y) = inside(v)
        touch(v, MotionEvent.ACTION_DOWN, x, y); touch(v, MotionEvent.ACTION_UP, x, y)
        touch(v, MotionEvent.ACTION_DOWN, v.width - 5f, v.height - 5f); touch(v, MotionEvent.ACTION_UP, v.width - 5f, v.height - 5f)
        assertNull(v.selected)
    }
}
