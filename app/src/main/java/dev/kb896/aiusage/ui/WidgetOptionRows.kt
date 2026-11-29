package dev.kb896.aiusage.ui

import androidx.compose.runtime.Composable
import dev.kb896.aiusage.widget.IntegrationRegistry
import dev.kb896.aiusage.widget.NotificationIntegration
import dev.kb896.aiusage.widget.WidgetOption
import dev.kb896.aiusage.widget.WidgetSettings
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * A widget's or an integration's settings, from its schema (widget.WidgetOption), in the
 * same Miuix rows as every other card in the app. The only place options become UI, so a
 * new widget never needs a line of Compose — and never gets a switch that looks almost,
 * but not quite, like the others.
 *
 * [onChange] gets the key and the new stored value, or null to put the option back to its
 * default (which removes it, so a later default reaches it).
 */
@Composable
internal fun WidgetOptionRows(
    activity: MainActivity,
    settings: WidgetSettings,
    onChange: (key: String, raw: String?) -> Unit,
) {
    for (o in settings.schema) {
        if (!settings.visible(o)) continue
        when (o) {
            is WidgetOption.Toggle -> MiuixSwitchRow(
                title = o.label,
                summary = o.summary,
                checked = settings.bool(o.key),
                onCheckedChange = { on -> onChange(o.key, on.toString()) },
            )
            is WidgetOption.Choice -> MiuixPillsRow(
                label = o.label,
                options = o.choices.map { it.label },
                selectedIndex = o.choices.indexOfFirst { it.id == settings.choice(o.key) }.coerceAtLeast(0),
                onSelect = { i -> onChange(o.key, o.choices[i].id) },
            )
            is WidgetOption.Colour -> {
                val c = settings.colour(o.key)
                MiuixColorRow(o.label, c, o.summary) {
                    activity.openColorPicker(c) { picked -> onChange(o.key, picked.toString()) }
                }
            }
            is WidgetOption.Slider -> {
                val v = settings.float(o.key)
                MiuixSliderRow(
                    label = o.label,
                    valueText = { x -> if (o.max - o.min > 10f) "${x.roundToInt()}${o.unit}" else "${"%.2f".format(x)}${o.unit}" },
                    value = v,
                    range = o.min..o.max,
                    isModified = abs(v - o.default) > (o.max - o.min) / 1000f,
                    onReset = { onChange(o.key, null) },
                    onChangeFinished = { x -> onChange(o.key, x.toString()) },
                )
            }
            is WidgetOption.Image -> {
                val path = settings.image(o.key)
                MiuixArrowRow(
                    title = o.label,
                    summary = if (path == null) (o.summary ?: "None") else "Tap to change",
                ) {
                    activity.pickWidgetImagePub(o.key) { stored -> onChange(o.key, stored) }
                }
                if (path != null) MiuixArrowRow(title = "Remove ${o.label.lowercase()}") { onChange(o.key, null) }
            }
            is WidgetOption.Permission -> {
                val granted = activity.hasPermissionPub(o.permission)
                MiuixArrowRow(
                    title = o.label,
                    summary = if (granted) "Allowed" else (o.summary ?: "Needed for this to work"),
                ) {
                    if (!granted) activity.askPermissionPub(o.permission)
                }
            }
        }
    }
}

/**
 * The integrations: one card listing each (widget.IntegrationRegistry), its on/off, whether
 * it may come over the music too, and its own options. Under Live activities, whose switch
 * it rides on — an integration is only ever a better reading of a live activity.
 */
@Composable
internal fun IntegrationsCard(activity: MainActivity) {
    val config = activity.uiConfigState.value
    val widgets = config.widgetsResolved
    MiuixSectionCard(title = "Integrations") {
        for (i in IntegrationRegistry.all) IntegrationRows(activity, i, widgets.prefs(i.id))
    }
}

@Composable
private fun IntegrationRows(activity: MainActivity, i: NotificationIntegration<*>, prefs: dev.kb896.aiusage.widget.IntegrationPrefs) {
    MiuixSwitchRow(
        title = i.displayName,
        summary = i.description.ifBlank { null },
        checked = prefs.enabled,
        onCheckedChange = { on -> activity.writeConfig { c -> c.withWidgets { it.withPrefs(i.id) { p -> p.copy(enabled = on) } } } },
    )
    if (!prefs.enabled) return
    // Only where it is a choice: an integration that must come over the music already does.
    if (i.priority == dev.kb896.aiusage.widget.LivePriority.OVER_CLOCK) {
        MiuixSwitchRow(
            title = "Show over music",
            summary = "Come to the front on the music page too, not only over the clock",
            checked = prefs.overMedia,
            onCheckedChange = { on -> activity.writeConfig { c -> c.withWidgets { it.withPrefs(i.id) { p -> p.copy(overMedia = on) } } } },
        )
    }
    WidgetOptionRows(activity, WidgetSettings(prefs.settings, i.options)) { key, raw ->
        activity.writeConfig { c ->
            c.withWidgets { w ->
                w.withPrefs(i.id) { p -> p.copy(settings = if (raw == null) p.settings - key else p.settings + (key to raw)) }
            }
        }
    }
}
