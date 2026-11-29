package dev.kb896.aiusage.rear

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.RectF
import android.os.BatteryManager
import dev.kb896.aiusage.widget.NormRect
import dev.kb896.aiusage.widget.PanelArea
import dev.kb896.aiusage.widget.RearWidget
import dev.kb896.aiusage.widget.WidgetData
import dev.kb896.aiusage.widget.WidgetFrame
import dev.kb896.aiusage.widget.WidgetHost
import dev.kb896.aiusage.widget.WidgetInputs
import dev.kb896.aiusage.widget.WidgetInstance
import dev.kb896.aiusage.widget.WidgetPage
import dev.kb896.aiusage.widget.WidgetRegistry
import dev.kb896.aiusage.widget.WidgetSettings
import dev.kb896.aiusage.widget.WidgetStyle
import dev.kb896.aiusage.widget.WidgetsConfig

/**
 * The widgets on the back, alive: one object per placed instance, attached while its page
 * is in view and detached when it is not, drawn where its layout says.
 *
 * Kept OUT of RearDialView, which only tells it three things — the config changed, which
 * page is in view, draw this page now — so the rules about lifecycles live in one small
 * file rather than being threaded through the panel's draw loop.
 *
 * DATA ONLY WHILE SOMETHING LOOKS AT IT. The battery receiver is registered while an
 * attached widget needs it and unregistered the moment none does; a widget on a page
 * nobody is looking at costs nothing. What the panel already has (the music, the
 * weather) it passes in with each frame instead.
 */
class WidgetLayer(
    private val host: WidgetHost,
    /** How a widget is made from its type: the registry, or a test's own. */
    private val catalog: (String) -> RearWidget? = WidgetRegistry::create,
) {

    private class Placed(var instance: WidgetInstance, val widget: RearWidget) {
        var attached = false
        val bounds = RectF()
        var settings: WidgetSettings = WidgetSettings(instance.settings, widget.options)
    }

    /** By uid, in drawing order. Host-drawn built-ins are never here: they have no [RearWidget.draw]. */
    private val placed = LinkedHashMap<String, Placed>()
    private var visible: WidgetPage? = null

    /** The whole page, for backdrops. */
    private val page_ = RectF(0f, 0f, dev.kb896.aiusage.Panel.WIDTH.toFloat(), dev.kb896.aiusage.Panel.HEIGHT.toFloat())

    /** The pages that have something for this layer to draw. */
    fun has(page: WidgetPage): Boolean = placed.values.any { it.instance.page == page }

    /**
     * The config changed. Instances that went are detached and dropped; new ones are built;
     * the rest keep their object (a spring mid-flight stays mid-flight) with new settings.
     */
    fun update(config: WidgetsConfig) {
        val wanted = config.instances
        for ((uid, p) in placed.toList()) {
            if (wanted.none { it.uid == uid && it.type == p.widget.id }) {
                if (p.attached) p.widget.onDetach()
                placed.remove(uid)
            }
        }
        val next = LinkedHashMap<String, Placed>()
        for (inst in wanted) {
            // The built-ins are the panel's to draw (LegacyWidgets); a type this build does not
            // know is kept in the config and simply not drawn.
            val p = placed[inst.uid] ?: catalog(inst.type)?.takeIf { !it.hostDrawn }?.let { Placed(inst, it) } ?: continue
            p.instance = inst
            p.settings = WidgetSettings(inst.settings, p.widget.options)
            next[inst.uid] = p
        }
        placed.clear()
        placed.putAll(next)
        show(visible)
    }

    /** [page] is in view now (null: none — asleep, always-on, another page). */
    fun show(page: WidgetPage?) {
        visible = page
        for (p in placed.values) {
            val want = p.instance.page == page
            if (want && !p.attached) { p.attached = true; p.widget.onAttach(host) }
            else if (!want && p.attached) { p.attached = false; p.widget.onDetach() }
        }
        syncSources()
    }

    /** Everything off: the panel is going away. */
    fun release() = show(null)

    /**
     * The widgets of [page], drawn in their places. [inputs] is what the panel knows; the
     * battery is filled in here, from this layer's own source. True while any wants another
     * frame soon.
     */
    fun draw(canvas: Canvas, page: WidgetPage, inputs: WidgetInputs, style: WidgetStyle, wallMs: Long, frameMs: Long): Boolean {
        var animating = false
        val all = inputs.copy(battery = battery ?: inputs.battery, calendar = calendar.next ?: inputs.calendar)
        // Backdrops first, under every widget, clipped to the page rather than to the widget.
        for (p in placed.values) {
            if (p.instance.page != page || !p.attached) continue
            val save = canvas.save()
            canvas.clipRect(page_)
            p.widget.drawBackdrop(canvas, page_, frameOf(p, all, style, wallMs, frameMs))
            canvas.restoreToCount(save)
        }
        for (p in placed.values) {
            if (p.instance.page != page || !p.attached) continue
            val frame = frameOf(p, all, style, wallMs, frameMs)
            val save = canvas.save()
            canvas.clipRect(p.bounds)
            p.widget.draw(canvas, frame)
            canvas.restoreToCount(save)
            if (p.widget.animating(frame)) animating = true
        }
        return animating
    }

    /** A tap at panel [x], [y] on [page]: to the topmost widget under it. True if one used it. */
    fun tap(page: WidgetPage, x: Float, y: Float, inputs: WidgetInputs, style: WidgetStyle, wallMs: Long, frameMs: Long): Boolean {
        for (p in placed.values.reversed()) {
            if (p.instance.page != page || !p.attached) continue
            val frame = frameOf(p, inputs, style, wallMs, frameMs)
            if (p.bounds.contains(x, y) && p.widget.onTap(x, y, frame)) return true
        }
        return false
    }

    private fun frameOf(p: Placed, inputs: WidgetInputs, style: WidgetStyle, wallMs: Long, frameMs: Long): WidgetFrame {
        PanelArea.toPanel(rectOf(p.instance, p.widget), p.bounds)
        return WidgetFrame(p.bounds, p.settings, inputs, style, wallMs, frameMs)
    }

    // ---- the battery, the one source this layer runs itself ------------------------

    private var battery: WidgetInputs.Battery? = null
    private var batteryReceiver: BroadcastReceiver? = null

    private fun syncSources() {
        val needs = placed.values.filter { it.attached }.flatMap { it.widget.needs }.toSet()
        if (WidgetData.BATTERY in needs && batteryReceiver == null) {
            val r = object : BroadcastReceiver() {
                override fun onReceive(c: Context?, i: Intent?) { i?.let { battery = batteryOf(it); host.redraw() } }
            }
            batteryReceiver = r
            // Sticky: the current level comes back at once, without waiting for a change.
            host.context.registerReceiver(r, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.let { battery = batteryOf(it) }
        } else if (WidgetData.BATTERY !in needs && batteryReceiver != null) {
            runCatching { host.context.unregisterReceiver(batteryReceiver) }
            batteryReceiver = null
            battery = null
        }
        if (WidgetData.CALENDAR in needs) calendar.start() else calendar.stop()
    }

    /** The calendar, read while a widget that needs it is on screen. */
    private val calendar = CalendarSource(host)

    companion object {
        /** Where an instance goes: its own layout, or its widget's default size, centred. */
        fun rectOf(instance: WidgetInstance, widget: RearWidget): NormRect =
            instance.frame?.sane() ?: NormRect.centred(widget.sizes.first())

        internal fun batteryOf(i: Intent): WidgetInputs.Battery? {
            val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
            if (level < 0 || scale <= 0) return null
            val status = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
            return WidgetInputs.Battery(level * 100 / scale, charging)
        }
    }
}
