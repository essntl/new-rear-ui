package dev.kb896.aiusage.widget

import android.graphics.Canvas

/**
 * The clock, the weather line and the music page, as widgets — ADAPTERS, not rewrites.
 *
 * Why not fold them in properly: each is drawn by RearDialView from fields of PanelConfig,
 * and each is tangled with the rest of the panel in ways that are its whole character —
 * the clock morphs into the hands and into always-on's (ClockGoo) and moves onto the live
 * activities' panel; the music page's transport and title travel between pages; the
 * weather line sits under whichever clock face is up. Moving any of that behind [draw]
 * would be a rewrite of the parts of a 16,000-line view that work, done blind, on a panel
 * that can only really be checked on the phone.
 *
 * So they are registered with [hostDrawn] set: the registry knows them, the config lists
 * them (WidgetMigration), the layout can place them, and RearDialView goes on drawing them
 * from the settings they always had, on the screens they always had. [draw] is never
 * called for them.
 */
object LegacyWidgets {
    const val CLOCK = "builtin.clock"
    const val WEATHER = "builtin.weather"
    const val MEDIA = "builtin.media"

    class Clock : RearWidget() {
        override val id = CLOCK
        override val displayName = "Clock"
        override val description = "The panel's own clock: digital or analog, with its always-on morph"
        override val hostDrawn = true
        override val sizes = listOf(WidgetSize(0.9f, 0.5f))
        override fun draw(canvas: Canvas, frame: WidgetFrame) = Unit
    }

    class Weather : RearWidget() {
        override val id = WEATHER
        override val displayName = "Weather line"
        override val description = "Today's weather under the clock"
        override val hostDrawn = true
        override val sizes = listOf(WidgetSize(0.9f, 0.12f))
        override val needs = setOf(WidgetData.WEATHER)
        override fun draw(canvas: Canvas, frame: WidgetFrame) = Unit
    }

    class Media : RearWidget() {
        override val id = MEDIA
        override val displayName = "Music"
        override val description = "What is playing, with its controls"
        override val hostDrawn = true
        override val pages = setOf(WidgetPage.MEDIA)
        override val sizes = listOf(WidgetSize(1f, 1f))
        override val needs = setOf(WidgetData.MEDIA)
        override fun draw(canvas: Canvas, frame: WidgetFrame) = Unit
    }
}
