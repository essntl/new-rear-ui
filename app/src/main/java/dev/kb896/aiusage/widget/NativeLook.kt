package dev.kb896.aiusage.widget

import kotlinx.serialization.Serializable

/**
 * The few things that set the look of every native surface at once (the music player, the
 * widgets, the live cards): one accent, whether the time sits in its pill, what is behind
 * the music and the clock pages, and how round the corners are. PanelConfig.look.
 *
 * FEW ON PURPOSE. Each is a choice someone would actually make about how their phone looks;
 * the long tail (per-surface padding, type scales) is the kind of option that makes a
 * surface look configurable rather than designed, so it is not here.
 *
 * Strings, not enums, for the same reason PanelConfig.clockFace is one: a value a later
 * build adds reads as the default here (see the resolvers), not as a broken config.
 */
@Serializable
data class NativeLook(
    /** Where the accent comes from: [ACCENT_FIXED], [ACCENT_WALLPAPER] or [ACCENT_MUSIC]. */
    val accentSource: String = ACCENT_FIXED,
    /** The accent when fixed, and the fallback for the others. */
    val accent: Int = WidgetStyle.DEFAULT_ACCENT,
    val timePill: Boolean = true,
    /** Behind the music page: [MEDIA_GLOW] (the cover's colour), [MEDIA_BLACK], [MEDIA_BLUR] (the cover, blurred). */
    val mediaBackground: String = MEDIA_GLOW,
    /** Behind the clock page: [CLOCK_PANEL] (the panel's own background), [CLOCK_BLACK], [CLOCK_GLOW] (the accent's glow). */
    val clockBackground: String = CLOCK_PANEL,
    /** [CORNERS_SOFT], [CORNERS_ROUND] or [CORNERS_SQUARE]. */
    val corners: String = CORNERS_SOFT,
) {
    /** The corner radius the corners preset stands for, panel units. */
    val radius: Float get() = when (corners) {
        CORNERS_ROUND -> 40f
        CORNERS_SQUARE -> 14f
        else -> WidgetStyle.DEFAULT_RADIUS
    }

    companion object {
        const val ACCENT_FIXED = "fixed"
        const val ACCENT_WALLPAPER = "wallpaper"
        const val ACCENT_MUSIC = "music"
        const val MEDIA_GLOW = "glow"
        const val MEDIA_BLACK = "black"
        const val MEDIA_BLUR = "blur"
        const val CLOCK_PANEL = "panel"
        const val CLOCK_BLACK = "black"
        const val CLOCK_GLOW = "glow"
        const val CORNERS_SOFT = "soft"
        const val CORNERS_ROUND = "round"
        const val CORNERS_SQUARE = "square"

        /**
         * The accent in force: the fixed one, the wallpaper's or the music cover's colour when
         * that is chosen AND known — and the fixed one whenever it is not (no wallpaper colours,
         * nothing playing). Opaque always. Pure.
         */
        fun accent(look: NativeLook, wallpaper: Int?, music: Int?): Int = when (look.accentSource) {
            ACCENT_WALLPAPER -> wallpaper ?: look.accent
            ACCENT_MUSIC -> music ?: look.accent
            else -> look.accent
        } or (0xFF shl 24)
    }
}
