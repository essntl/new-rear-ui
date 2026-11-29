package dev.kb896.aiusage.widget

/**
 * Every widget the app knows. ADDING ONE IS ONE LINE HERE — its constructor — and the file
 * it lives in. See docs/WIDGETS.md.
 *
 * Constructors rather than instances: each widget placed on the back gets an object of its
 * own (a seconds hand keeps its own spring), and two of a kind must not share one.
 */
object WidgetRegistry {

    private val factories: List<() -> RearWidget> = listOf(
        { LegacyWidgets.Clock() },
        { LegacyWidgets.Weather() },
        { LegacyWidgets.Media() },
        { GlowClockWidget() },
        { StackedClockWidget() },
        { BatteryWidget() },
        { CalendarWidget() },
    )

    /**
     * One of each, for what they say about themselves: names, options, sizes. Built once;
     * constructing a widget does nothing (RearWidget), so this is cheap and safe on the
     * phone side.
     */
    val specs: List<RearWidget> by lazy { build(factories) }

    /** The widget with [id], described; null for one this build does not have. */
    fun spec(id: String): RearWidget? = specs.firstOrNull { it.id == id }

    /** A fresh widget of type [id] to draw, or null. */
    fun create(id: String): RearWidget? = factories.firstNotNullOfOrNull { f -> f().takeIf { it.id == id } }

    /** What can be added to [page] by the user: not the built-ins, which have their own switches. */
    fun addable(page: WidgetPage): List<RearWidget> = specs.filter { page in it.pages && !it.hostDrawn }

    /** [settings] for an instance of [id], read through its schema. Unknown types read as empty. */
    fun settings(id: String, values: Map<String, String>): WidgetSettings =
        WidgetSettings(values, spec(id)?.options.orEmpty())

    /**
     * The registry's own sanity, as a function so a test can hold it to it: ids unique and
     * well-formed, option keys unique within each widget, every widget with a size.
     */
    internal fun build(factories: List<() -> RearWidget>): List<RearWidget> {
        val all = factories.map { it() }
        val ids = HashSet<String>()
        for (w in all) {
            require(ID.matches(w.id)) { "widget id '${w.id}' must be lower-case and dotted" }
            require(ids.add(w.id)) { "two widgets are called '${w.id}'" }
            require(w.sizes.isNotEmpty()) { "'${w.id}' has no size" }
            val keys = HashSet<String>()
            for (o in w.options) require(keys.add(o.key)) { "'${w.id}' has two options called '${o.key}'" }
            for (o in w.options) o.dependsOn?.let { d ->
                require(w.options.any { it.key == d && it is WidgetOption.Toggle }) { "'${w.id}'.${o.key} depends on '$d', which is not a switch" }
            }
        }
        return all
    }

    private val ID = Regex("[a-z][a-z0-9_]*(\\.[a-z][a-z0-9_]*)*")
}
