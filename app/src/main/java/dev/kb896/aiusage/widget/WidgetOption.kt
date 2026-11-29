package dev.kb896.aiusage.widget

/**
 * One thing a widget or an integration lets you change, described rather than drawn.
 *
 * THE SETTINGS SCREEN IS GENERATED FROM THESE. A widget lists its options and the phone
 * side renders them with the same Miuix rows every other screen uses (WidgetOptionRows),
 * so a new widget gets a settings card without anybody writing Compose for it — and,
 * more to the point, without anybody writing a SECOND kind of switch that looks almost
 * like the real one.
 *
 * Values are stored as strings in [WidgetSettings], keyed by [key]. That is deliberate:
 * a typed field per option would mean a serializer per widget, and a config written by a
 * newer build — an option this build has never heard of — must survive being loaded and
 * saved by this one. A map of strings carries anything it does not understand straight
 * through.
 *
 * Keys are part of the saved format. Rename one and everybody's choice for it is lost.
 */
sealed class WidgetOption {
    abstract val key: String
    abstract val label: String
    abstract val summary: String?

    /**
     * Shown only while the [Toggle] with this key is on. One level, on purpose: a
     * settings card whose rows appear and disappear in chains is a puzzle, not a card.
     */
    abstract val dependsOn: String?

    /** The value a fresh instance starts with, as it is stored. */
    abstract val defaultRaw: String

    data class Toggle(
        override val key: String,
        override val label: String,
        val default: Boolean,
        override val summary: String? = null,
        override val dependsOn: String? = null,
    ) : WidgetOption() {
        override val defaultRaw: String get() = default.toString()
    }

    /** One of a few named values, shown as the pill row the rest of the app uses. */
    data class Choice(
        override val key: String,
        override val label: String,
        val choices: List<Item>,
        val default: String = choices.first().id,
        override val summary: String? = null,
        override val dependsOn: String? = null,
    ) : WidgetOption() {
        init { require(choices.isNotEmpty()) { "a choice of nothing: $key" } }
        override val defaultRaw: String get() = default

        /** [id] is what is stored, [label] what is shown. Ids are saved: never rename one. */
        data class Item(val id: String, val label: String)
    }

    /** An opaque ARGB colour, through the app's colour picker. */
    data class Colour(
        override val key: String,
        override val label: String,
        val default: Int,
        override val summary: String? = null,
        override val dependsOn: String? = null,
    ) : WidgetOption() {
        override val defaultRaw: String get() = default.toString()
    }

    data class Slider(
        override val key: String,
        override val label: String,
        val min: Float,
        val max: Float,
        val default: Float,
        /** What the value is shown as: "%", " px", or nothing. */
        val unit: String = "",
        override val summary: String? = null,
        override val dependsOn: String? = null,
    ) : WidgetOption() {
        init { require(max > min) { "an empty range: $key" } }
        override val defaultRaw: String get() = default.toString()
    }

    /**
     * A picture chosen through the app's own import and crop (ArtImport, CropActivity),
     * stored as the path of the copy the app keeps. Empty for none.
     */
    data class Image(
        override val key: String,
        override val label: String,
        override val summary: String? = null,
        override val dependsOn: String? = null,
    ) : WidgetOption() {
        override val defaultRaw: String get() = ""
    }

    /**
     * A runtime permission the widget cannot work without — the calendar's, say. Shown as
     * a row that asks for it, and as granted once it is; it stores nothing of its own
     * (the system is the record of whether it was granted).
     */
    data class Permission(
        override val key: String,
        override val label: String,
        val permission: String,
        override val summary: String? = null,
        override val dependsOn: String? = null,
    ) : WidgetOption() {
        override val defaultRaw: String get() = ""
    }
}

/**
 * An instance's option values, read through its schema.
 *
 * EVERY READ HAS AN ANSWER. A missing key, a value of the wrong shape, a choice that is
 * no longer offered, a slider value outside its range: each reads as the option's
 * default rather than failing, because the alternative is a panel that cannot draw
 * because a config was edited by hand or written by a different build. The same rule
 * PanelConfig follows with coerceInputValues, at the level of one option.
 */
class WidgetSettings(
    val values: Map<String, String>,
    val schema: List<WidgetOption>,
) {
    private fun option(key: String): WidgetOption =
        schema.firstOrNull { it.key == key } ?: throw IllegalArgumentException("no option '$key'")

    fun bool(key: String): Boolean {
        val o = option(key) as WidgetOption.Toggle
        return values[key]?.toBooleanStrictOrNull() ?: o.default
    }

    fun colour(key: String): Int {
        val o = option(key) as WidgetOption.Colour
        // Opaque, always: a colour picked half-transparent is a colour nobody meant.
        return (values[key]?.toIntOrNull() ?: o.default) or OPAQUE
    }

    fun float(key: String): Float {
        val o = option(key) as WidgetOption.Slider
        val v = values[key]?.toFloatOrNull()?.takeIf { it.isFinite() } ?: return o.default
        return v.coerceIn(o.min, o.max)
    }

    fun choice(key: String): String {
        val o = option(key) as WidgetOption.Choice
        val v = values[key]
        return if (v != null && o.choices.any { it.id == v }) v else o.default
    }

    /** An [WidgetOption.Image]'s path, or null for none. */
    fun image(key: String): String? {
        option(key) as WidgetOption.Image
        return values[key]?.takeIf { it.isNotBlank() }
    }

    /** Whether [o] is shown, given what it depends on. */
    fun visible(o: WidgetOption): Boolean = o.dependsOn?.let { bool(it) } ?: true

    /** These values with [key] set to [raw]. Keys this build does not know are kept. */
    fun with(key: String, raw: String): Map<String, String> = values + (key to raw)

    /** These values with [key] back to its default: removed, so a later default reaches it. */
    fun reset(key: String): Map<String, String> = values - key

    private companion object {
        const val OPAQUE = 0xFF shl 24
    }
}
