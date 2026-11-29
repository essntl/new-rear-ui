package dev.kb896.aiusage.widget

import android.graphics.Canvas
import android.graphics.RectF
import android.graphics.Typeface
import dev.kb896.aiusage.Panel

/**
 * Something drawn on the back that is not part of the panel's own furniture: a clock face,
 * a battery, the next meeting. See docs/WIDGETS.md for how to write one.
 *
 * ONE FILE AND ONE LINE. A widget is a subclass of this, and the line is its constructor
 * in [WidgetRegistry]. Everything else — where its settings appear, how they are saved,
 * when it is started and stopped, where on the panel it goes and how it is moved — is
 * the framework's, so a widget cannot get any of it subtly different from its neighbours.
 *
 * CONSTRUCTING ONE MUST DO NOTHING. The registry builds each widget once just to read its
 * name and its options for the settings screen, on the phone side, where there is no rear
 * display to draw on. Anything that costs — a receiver, a query, a bitmap — belongs in
 * [onAttach], and is undone in [onDetach].
 *
 * Drawn in PANEL UNITS (904 x 572 on the 17 Pro, see Panel): the host scales the canvas to
 * the real display, as it does for everything else on the back.
 */
abstract class RearWidget {

    /** Stored in saved configs: never change it once shipped. Lower-case, dotted. */
    abstract val id: String

    /** What the settings call it. */
    abstract val displayName: String

    /** One line under the name in the picker. */
    open val description: String = ""

    /** Which pages it may be put on. */
    open val pages: Set<WidgetPage> = setOf(WidgetPage.CLOCK)

    /**
     * The sizes it is designed for, as fractions of the usable area (see [PanelArea]); the
     * first is where a new one starts. The layout editor snaps to these and will not take
     * the widget below the smallest.
     */
    abstract val sizes: List<WidgetSize>

    /** Whether resizing keeps the first size's shape (a round dial: yes). */
    open val keepsAspect: Boolean = false

    /** What it lets you change. See [WidgetOption]. */
    open val options: List<WidgetOption> = emptyList()

    /**
     * What it reads. The host starts a source only while a widget that needs it is attached
     * (a calendar query costs; a clock does not), and leaves the rest of [WidgetInputs] null.
     */
    open val needs: Set<WidgetData> = emptySet()

    /**
     * Drawn by the panel itself, not by [draw] — the clock, weather and music the panel has
     * always had. They take part in the registry and in layout, and keep their own code: see
     * LegacyWidgets for why.
     */
    open val hostDrawn: Boolean = false

    /** On screen now (its page is in view and the panel is awake). Start what costs here. */
    open fun onAttach(host: WidgetHost) {}

    /** Off screen. Stop everything [onAttach] started; [draw] is not called again until it is. */
    open fun onDetach() {}

    /** One frame, inside [WidgetFrame.bounds]. Never allocate here if it can be helped. */
    abstract fun draw(canvas: Canvas, frame: WidgetFrame)

    /**
     * What it lays on the page BEHIND every widget, unclipped by its own bounds: a light that
     * fills the panel (the glow clock's). [panel] is the whole page, panel units. Most widgets
     * draw nothing here; one that does must keep it soft, since others stand on it.
     */
    open fun drawBackdrop(canvas: Canvas, panel: RectF, frame: WidgetFrame) {}

    /** A tap inside its bounds. True if it used it; false lets it fall through to the page. */
    open fun onTap(x: Float, y: Float, frame: WidgetFrame): Boolean = false

    /**
     * Whether the next frame will look different from this one for a reason other than the
     * minute changing — a seconds hand, a glow breathing. The panel redraws on demand, and
     * a widget that says no while it is moving simply stops.
     */
    open fun animating(frame: WidgetFrame): Boolean = false
}

/** The pages a widget can live on. Stored by name. */
enum class WidgetPage { CLOCK, MEDIA }

/** The data the host can hand a widget. See [RearWidget.needs]. */
enum class WidgetData { BATTERY, MEDIA, WEATHER, CALENDAR }

/**
 * A size in fractions of the usable area: [w] of its width, [h] of its height.
 * The usable area is the panel right of the camera cutout — see [PanelArea].
 */
data class WidgetSize(val w: Float, val h: Float) {
    init { require(w > 0f && h > 0f && w <= 1f && h <= 1f) { "not a size: $w x $h" } }
}

/**
 * Where on the panel a widget may be: everything right of the camera cutout, which is
 * glass over lenses rather than display (Panel.CUTOUT_RIGHT). Normalised layouts are
 * fractions of THIS, not of the panel, so no layout can ever put a widget under the
 * cameras, and a panel with a different cutout keeps every layout meaningful.
 */
object PanelArea {
    val left: Float get() = Panel.CUTOUT_RIGHT.toFloat()
    val top: Float = 0f
    val right: Float get() = Panel.WIDTH.toFloat()
    val bottom: Float get() = Panel.HEIGHT.toFloat()
    val width: Float get() = right - left
    val height: Float get() = bottom - top

    /** A normalised rect in panel units, into [out]. */
    fun toPanel(n: NormRect, out: RectF): RectF {
        out.set(left + n.l * width, top + n.t * height, left + n.r * width, top + n.b * height)
        return out
    }
}

/** What the widget is given each frame. */
class WidgetFrame(
    /** Where it is, in panel units. Already clear of the cutout. */
    val bounds: RectF,
    val settings: WidgetSettings,
    val inputs: WidgetInputs,
    val style: WidgetStyle,
    /** System.currentTimeMillis(): what a clock reads. */
    val wallMs: Long,
    /** SystemClock.uptimeMillis(): what an animation reads. */
    val frameMs: Long,
)

/**
 * The look every widget shares, so they agree with each other and with the panel: one
 * face, one accent, one corner radius. Widgets read these rather than choosing their own.
 */
data class WidgetStyle(
    /** The panel's face (PanelType.face) at a medium weight; [weighted] for heavier cuts. */
    val face: Typeface,
    val weighted: (Int) -> Typeface = { face },
    /** The one accent for this surface. */
    val accent: Int = DEFAULT_ACCENT,
    /** Corner radius for cards and pills, panel units. */
    val radius: Float = DEFAULT_RADIUS,
    /** Multiplies text sizes: the face's own correction (PanelType.Face.scale). */
    val typeScale: Float = 1f,
    /** How dimmed the panel is (always-on), 0 awake to 1 fully dim. Widgets fade their glow with it. */
    val dim: Float = 0f,
) {
    companion object {
        /** HyperOS green, as in the reference card's glow. */
        const val DEFAULT_ACCENT = 0xFF3DDC84.toInt()
        const val DEFAULT_RADIUS = 28f
    }
}

/**
 * What the host knows that a widget may want. Each field is null unless a widget that is
 * attached asked for it ([RearWidget.needs]) and the host has an answer.
 */
data class WidgetInputs(
    val battery: Battery? = null,
    val media: MediaNow? = null,
    /** A line the panel's weather already composes ("12° Rain"), or null. */
    val weather: String? = null,
    val calendar: CalendarNext? = null,
    val is24Hour: Boolean = true,
) {
    data class Battery(val percent: Int, val charging: Boolean)

    data class MediaNow(
        val title: String,
        val artist: String,
        val playing: Boolean,
        val artPath: String,
        val progress: Float?,
    )

    data class CalendarNext(
        val title: String,
        val beginMs: Long,
        val endMs: Long,
        val allDay: Boolean,
        val location: String,
        val color: Int,
    )

    companion object {
        val NONE = WidgetInputs()
    }
}

/** What a widget can ask of the panel it is on. */
interface WidgetHost {
    val context: android.content.Context

    /** Draw again soon: something the widget watches has changed. Safe from any thread. */
    fun redraw()
}
