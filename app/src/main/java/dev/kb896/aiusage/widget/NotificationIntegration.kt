package dev.kb896.aiusage.widget

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * A notification, as an integration gets to read it: plain values, no Android types.
 *
 * PURE ON PURPOSE. The thing an integration gets wrong is the parsing — a unit it did not
 * expect, a locale that puts the number after the word — and that is only testable if the
 * input can be written down in a test as a fixture. NotificationRelay builds one of these
 * from the real StatusBarNotification (IntegrationSnapshots); a test builds one by hand.
 */
data class NotificationSnapshot(
    val pkg: String,
    val key: String = "",
    val channelId: String? = null,
    val category: String? = null,
    val ongoing: Boolean = true,
    /** EXTRA_TITLE, EXTRA_TEXT, EXTRA_SUB_TEXT, EXTRA_BIG_TEXT, EXTRA_INFO_TEXT; empty when absent. */
    val title: String = "",
    val text: String = "",
    val subText: String = "",
    val bigText: String = "",
    val infoText: String = "",
    val progress: Int = 0,
    val progressMax: Int = 0,
    val indeterminate: Boolean = false,
    /** Notification.when, wall-clock ms; 0 for none. */
    val whenMs: Long = 0L,
    val chronometer: Boolean = false,
    val countDown: Boolean = false,
    val color: Int = 0,
    /** The large icon, already written to a file the panel can read (or empty). */
    val largeIconPath: String = "",
    /** The notification's action buttons' titles, in order. */
    val actions: List<String> = emptyList(),
    /**
     * Every other extra that is text or a number, stringified, by its key — what an
     * integration reads when an app keeps its facts in keys of its own.
     */
    val extras: Map<String, String> = emptyMap(),
    /**
     * The words set in the notification's own layout (RemoteViews), in the order they are
     * laid out, for apps that draw their notification rather than filling in the extras.
     * Empty when it has none, or none could be read.
     */
    val remoteTexts: List<String> = emptyList(),
    /**
     * The same words by the view they sit in, named as the app's own layout names them
     * ("nav_title"): the most reliable way to read an app that draws its notification, when
     * its ids are known. Empty when the layout was not read.
     */
    val remoteById: Map<String, String> = emptyMap(),
    /** The first picture in that layout (a turn's arrow), written to a file; empty for none. */
    val remoteIconPath: String = "",
    /** System.currentTimeMillis() when it was read: what "arrives in 4 min" is counted from. */
    val readAtMs: Long = 0L,
) {
    /** Every line of words it carries, in the order an integration should trust them. */
    val lines: List<String>
        get() = listOf(title, text, bigText, subText, infoText).filter { it.isNotBlank() } + remoteTexts
}

/**
 * Which notifications an integration is about. Every set that is not empty must match;
 * [packages] must never be empty — an integration that reads every app's notifications is
 * a privacy decision, not a parser.
 */
data class NotificationMatch(
    val packages: Set<String>,
    val channels: Set<String> = emptySet(),
    val categories: Set<String> = emptySet(),
    /** Only while it cannot be swiped away: the trip is under way, not over. */
    val ongoingOnly: Boolean = true,
) {
    init { require(packages.isNotEmpty()) { "an integration must name the apps it reads" } }

    fun matches(n: NotificationSnapshot): Boolean =
        n.pkg in packages &&
            (channels.isEmpty() || n.channelId in channels) &&
            (categories.isEmpty() || n.category in categories) &&
            (!ongoingOnly || n.ongoing)
}

/**
 * When an integration's card may come to the front by itself, rather than wait in the live
 * activities' panel for somebody to swipe to it.
 */
enum class LivePriority {
    /** Never: it waits on the live panel. */
    QUIET,
    /** Over the clock page, the panel's home. The music page keeps the front unless the user said otherwise. */
    OVER_CLOCK,
    /** Over the clock and the music alike. For what cannot wait: a turn coming up. */
    OVER_MEDIA,
}

/**
 * What an integration's card shows, in the layout of the reference's car card: a big
 * figure and its unit, a thin bar under it, a line under that, a picture on the right and
 * the notification's buttons along the bottom. Every field but [big] may be empty.
 *
 * Serialised to cross to the :rear process (EXTRA_LIVE_CARD): the panel draws cards and
 * knows nothing about Maps or Uber, so a new integration needs nothing on that side.
 */
@Serializable
data class LiveCard(
    /** Which integration made it. */
    val source: String,
    /** "560", "1.2", "Now" — the one thing to read from across a room. */
    val big: String,
    /** "km", "min" — set small after [big]. */
    val unit: String = "",
    /** The line in its own right under the figure: "Turn left onto Karl Johans gate". */
    val headline: String = "",
    /** The quieter line: "4 min left · 10:42". */
    val secondary: String = "",
    /** A small spinner after [secondary]: still working it out (a delivery being prepared). */
    val busy: Boolean = false,
    /** 0 to 1; below 0 for no bar. */
    val progress: Float = -1f,
    /**
     * The picture on the right, a file's path; empty to use the notification's own large
     * icon (Live.picture). [heroMono]: it is a glyph — a turn's arrow — to be tinted, not a photo.
     */
    val hero: String = "",
    val heroMono: Boolean = false,
    /** The card's one accent; 0 for the app's own colour. */
    val accent: Int = 0,
    /** Whether a tap on the card opens the app on the front screen. */
    val opens: Boolean = true,
    /** See [LivePriority]; the user's IntegrationPrefs.overMedia can raise OVER_CLOCK. */
    val priority: LivePriority = LivePriority.OVER_CLOCK,
) {
    fun encode(): String = json.encodeToString(serializer(), this)

    companion object {
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false; coerceInputValues = true }

        /** Never throws: a card that cannot be read is drawn as the plain live card it came with. */
        fun decode(raw: String?): LiveCard? =
            if (raw.isNullOrBlank()) null else runCatching { json.decodeFromString(serializer(), raw) }.getOrNull()
    }
}

/**
 * An app's ongoing notification, read into a typed state [S] and shown as a [LiveCard].
 * Google Maps' navigation is the first; see docs/WIDGETS.md for adding another.
 *
 * Two steps, not one, so each can be tested on its own: [parse] is all the knowledge about
 * the app (its keys, its wording in every language), [card] is all the presentation. The
 * state in between is what a test asserts on.
 */
abstract class NotificationIntegration<S : Any> {
    /** Stored in saved configs (IntegrationPrefs): never change it once shipped. */
    abstract val id: String
    abstract val displayName: String
    open val description: String = ""
    abstract val match: NotificationMatch
    open val priority: LivePriority = LivePriority.OVER_CLOCK
    /**
     * Whether to read the notification's own layout every time (IntegrationSnapshots), not only
     * when the extras say too little: for an app known to keep its facts — or its picture — there.
     */
    open val readsLayout: Boolean = false
    /** Settings beyond on/off and over-music, rendered like a widget's. */
    open val options: List<WidgetOption> = emptyList()

    /** What the notification says, or null if it is not one this understands (yet). */
    abstract fun parse(n: NotificationSnapshot, settings: WidgetSettings): S?

    /** How [state] is shown. */
    abstract fun card(state: S, n: NotificationSnapshot, settings: WidgetSettings): LiveCard

    /** [n] as a card, if it is this integration's and it can read it. */
    fun read(n: NotificationSnapshot, values: Map<String, String> = emptyMap()): LiveCard? {
        if (!match.matches(n)) return null
        val settings = WidgetSettings(values, options)
        val state = runCatching { parse(n, settings) }.getOrNull() ?: return null
        return card(state, n, settings)
    }
}

/**
 * Every integration the app has. ADDING ONE IS ONE LINE HERE, and its file.
 */
object IntegrationRegistry {

    val all: List<NotificationIntegration<*>> by lazy {
        checked(
            listOf(
                GoogleMapsNavigation(),
            ),
        )
    }

    fun byId(id: String): NotificationIntegration<*>? = all.firstOrNull { it.id == id }

    /**
     * The card for [n], from the first enabled integration that reads it — null for none, and
     * the notification then goes on as an ordinary live activity, if it is one.
     */
    fun read(n: NotificationSnapshot, widgets: WidgetsConfig, integrations: List<NotificationIntegration<*>> = all): LiveCard? {
        for (i in integrations) {
            val prefs = widgets.prefs(i.id)
            if (!prefs.enabled) continue
            val card = i.read(n, prefs.settings) ?: continue
            // The user's "over the music too" raises it; it never lowers what the app needs.
            val raised = if (prefs.overMedia && card.priority == LivePriority.OVER_CLOCK) LivePriority.OVER_MEDIA else card.priority
            return card.copy(priority = raised)
        }
        return null
    }

    /** Whether any integration could want [pkg]'s notifications: the relay's cheap first test. */
    fun wants(pkg: String, integrations: List<NotificationIntegration<*>> = all): Boolean =
        integrations.any { pkg in it.match.packages }

    /** Whether an integration for [pkg] wants its layout read every time. */
    fun readsLayout(pkg: String, integrations: List<NotificationIntegration<*>> = all): Boolean =
        integrations.any { pkg in it.match.packages && it.readsLayout }

    internal fun checked(list: List<NotificationIntegration<*>>): List<NotificationIntegration<*>> {
        val ids = HashSet<String>()
        for (i in list) require(ids.add(i.id)) { "two integrations are called '${i.id}'" }
        return list
    }
}

/**
 * Whether a card may take the front of the panel by itself — the rule between integrations,
 * the music page and the clock. Pure: RearDialView asks it when a card arrives or changes.
 */
object LiveArbiter {

    /** Which of the panel's pages is in front when the card arrives. */
    enum class Showing { CLOCK, MEDIA, OTHER }

    /**
     * [priority] the card's; [showing] the page in front; [dismissed]: the user put this
     * card's panel away while it was up, and it is the same trip — it does not come back
     * until it is a new one; [busy]: something else holds the panel (a call ringing, a
     * shared photo, the control centre, a finger on the glass).
     */
    fun takesFront(priority: LivePriority, showing: Showing, dismissed: Boolean, busy: Boolean): Boolean {
        if (dismissed || busy) return false
        return when (priority) {
            LivePriority.QUIET -> false
            LivePriority.OVER_CLOCK -> showing == Showing.CLOCK
            LivePriority.OVER_MEDIA -> showing == Showing.CLOCK || showing == Showing.MEDIA
        }
    }
}
