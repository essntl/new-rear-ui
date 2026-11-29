package dev.kb896.aiusage.widget

import kotlinx.serialization.Serializable

/**
 * Every widget on the back, and every integration's settings. Saved as one field of
 * PanelConfig (`widgets`), so it rides the same blob, the same lenient codec and the same
 * payload to the :rear process as everything else — no second store to keep in step.
 *
 * NULL IN EVERY CONFIG SAVED BEFORE THIS EXISTED, and that is the migration: see
 * [WidgetMigration.resolve]. A config is only ever written with a [WidgetsConfig] once the
 * user changes something here, so an upgrade changes nothing about what is drawn.
 */
@Serializable
data class WidgetsConfig(
    /** The shape of this block. Raised when a later build has to rewrite older ones. */
    val version: Int = CURRENT_VERSION,
    /** In drawing order: later ones over earlier ones. */
    val instances: List<WidgetInstance> = emptyList(),
    /** By integration id (NotificationIntegration.id). Missing: that integration's defaults. */
    val integrations: Map<String, IntegrationPrefs> = emptyMap(),
) {
    fun on(page: WidgetPage): List<WidgetInstance> = instances.filter { it.page == page }

    fun prefs(integration: String): IntegrationPrefs = integrations[integration] ?: IntegrationPrefs()

    fun withPrefs(integration: String, edit: (IntegrationPrefs) -> IntegrationPrefs): WidgetsConfig =
        copy(integrations = integrations + (integration to edit(prefs(integration))))

    fun withInstance(uid: String, edit: (WidgetInstance) -> WidgetInstance): WidgetsConfig =
        copy(instances = instances.map { if (it.uid == uid) edit(it) else it })

    companion object {
        const val CURRENT_VERSION = 1
    }
}

/**
 * One widget placed on the back. [type] is the widget's id (RearWidget.id); [uid] tells two
 * of the same kind apart and never changes. A [type] this build does not know is KEPT and
 * not drawn — a config from a newer build must survive a round trip through an older one.
 */
@Serializable
data class WidgetInstance(
    val uid: String,
    val type: String,
    val page: WidgetPage = WidgetPage.CLOCK,
    val settings: Map<String, String> = emptyMap(),
    /** Where it is, in fractions of the usable area (PanelArea). Null: its default place. */
    val frame: NormRect? = null,
)

/**
 * A rectangle in fractions of the usable area (PanelArea): 0,0 its top left, 1,1 its
 * bottom right. Normalised so a layout means the same on a panel of another size.
 */
@Serializable
data class NormRect(val l: Float, val t: Float, val r: Float, val b: Float) {
    val width: Float get() = r - l
    val height: Float get() = b - t
    val cx: Float get() = (l + r) / 2f
    val cy: Float get() = (t + b) / 2f

    /** Inside the area and at least [min] across each way: what any stored rect is read as. */
    fun sane(min: Float = MIN_SIDE): NormRect {
        val w = width.coerceIn(min, 1f)
        val h = height.coerceIn(min, 1f)
        val left = l.coerceIn(0f, 1f - w)
        val top = t.coerceIn(0f, 1f - h)
        return NormRect(left, top, left + w, top + h)
    }

    companion object {
        const val MIN_SIDE = 0.08f

        /** [size] centred in the area. */
        fun centred(size: WidgetSize) = NormRect((1f - size.w) / 2f, (1f - size.h) / 2f, (1f + size.w) / 2f, (1f + size.h) / 2f)
    }
}

/**
 * One integration's settings. [enabled] by default: an integration only ever shows what an
 * app already put in a notification, behind the live-activities switch the user turned on.
 */
@Serializable
data class IntegrationPrefs(
    val enabled: Boolean = true,
    /**
     * Comes to the front over the music page too, not only over the clock. Off by default:
     * somebody who swiped to their music chose to look at it.
     */
    val overMedia: Boolean = false,
    val settings: Map<String, String> = emptyMap(),
)

/**
 * From the panel's older, flat settings to [WidgetsConfig].
 *
 * The clock, weather line and music page were never widgets — they are fields of
 * PanelConfig, read in a dozen places in RearDialView. They become instances of the
 * built-in adapters (LegacyWidgets), which take part in the registry and in layout while
 * the panel goes on drawing them from the fields it always read, and their own switches go
 * on deciding whether they show. So this migration moves no settings and switches nothing
 * on or off: it only puts the built-ins in the list, at their default places. Nothing
 * about what is drawn changes, which is the only safe thing for a migration to do to a
 * panel nobody is looking at while it upgrades.
 */
object WidgetMigration {

    /** Uids for the built-ins: fixed, so a migration run twice yields the same config. */
    const val CLOCK_UID = "builtin-clock"
    const val WEATHER_UID = "builtin-weather"
    const val MEDIA_UID = "builtin-media"

    /** The built-ins every config has, in drawing order. */
    val BUILT_INS = listOf(
        WidgetInstance(CLOCK_UID, LegacyWidgets.CLOCK, WidgetPage.CLOCK),
        WidgetInstance(WEATHER_UID, LegacyWidgets.WEATHER, WidgetPage.CLOCK),
        WidgetInstance(MEDIA_UID, LegacyWidgets.MEDIA, WidgetPage.MEDIA),
    )

    /**
     * [stored] as this build reads it: null (a config from before widgets) is the built-ins
     * alone; a stored block is brought to [WidgetsConfig.CURRENT_VERSION] and repaired —
     * duplicate uids (the second loses), rects outside the area, a built-in missing.
     * Idempotent: resolving a resolved config changes nothing.
     */
    fun resolve(stored: WidgetsConfig?): WidgetsConfig {
        val base = stored ?: WidgetsConfig()
        val seen = HashSet<String>()
        val clean = base.instances.filter { seen.add(it.uid) }.map { it.copy(frame = it.frame?.sane()) }
        val missing = BUILT_INS.filter { b -> clean.none { it.uid == b.uid } }
        return base.copy(
            version = maxOf(base.version, WidgetsConfig.CURRENT_VERSION),
            instances = missing + clean,
        )
    }

    /** A uid for a new instance of [type], unlike any in [taken]. */
    fun newUid(type: String, taken: Collection<String>): String {
        val base = type.substringAfterLast('.')
        var n = 1
        while ("$base-$n" in taken) n++
        return "$base-$n"
    }
}
