package dev.kb896.aiusage.widget

/**
 * GOOGLE MAPS' NAVIGATION, read from its notification — no Maps SDK, no keys. The first
 * integration (NotificationIntegration): the next turn's distance as the card's big figure,
 * the instruction under it, the time and distance left and the arrival time on the quiet
 * line, the turn's arrow as the picture, and a thin bar for how much of the trip is behind.
 *
 * TWO SHAPES OF THE SAME NOTIFICATION, and both are read:
 *
 *  - THE CLASSIC ONE draws itself (RemoteViews). The facts are in views Maps names
 *    `nav_title` (the distance: "350 m"), `nav_description` (the instruction) and
 *    `nav_time` / `header_text` (the summary: "12 min · 4.2 km · 10:42"), and the arrow is an
 *    ImageView in it — known from GMapsParser (3v1n0), which reads the same layout. The
 *    lock-screen variant joins distance and instruction in one line instead.
 *  - ANDROID 16'S LIVE UPDATE puts it in the plain extras — the distance as the title, the
 *    instruction as the text, the summary as the sub-text — with a ProgressStyle progress.
 *
 * Which is which is not assumed: every line is classified by what it looks like (a
 * distance, a summary with a clock time in it, words), the named views first because they
 * are surest. That is also what makes the languages work: units and words differ, but a
 * distance is a number and a unit in every one, and an arrival time is a clock time.
 *
 * Parsed for English, Norwegian and Chinese (simplified and traditional) — the owner's phone
 * is a Chinese ROM with English or Norwegian Maps. Other languages still mostly work, for
 * the same reason; what may be missed is their words for a unit.
 *
 * NOT VERIFIED AGAINST A REAL NOTIFICATION: the fixtures in GoogleMapsNavigationTest are
 * built from the layout ids above and Maps' on-screen wording, not captured from a phone.
 * LiveDump (debug builds) writes what a real one carries, to check them against.
 */
class GoogleMapsNavigation : NotificationIntegration<GoogleMapsNavigation.State>() {

    data class State(
        /** The next manoeuvre's distance: "350", "1,2", "0.2"; null while rerouting. */
        val distance: String?,
        /** Its unit, as written, normalised to Latin for the Chinese ones: "m", "km", "mi", "ft". */
        val unit: String,
        val instruction: String,
        /** What is left, as Maps words it: "12 min", "1 t 5 min", "12 分钟". Empty for none. */
        val timeLeft: String,
        val distanceLeft: String,
        /** The arrival clock time: "10:42", "10:42 PM". Empty for none. */
        val eta: String,
        /** How much of the trip is done, 0..1; null when it cannot be known. */
        val progress: Float?,
        /** The arrow from its layout, a file, or empty (then the large icon is used). */
        val arrow: String,
        val rerouting: Boolean,
    )

    override val id = ID
    override val displayName = "Google Maps navigation"
    override val description = "The next turn, how far, and when you arrive"
    override val match = NotificationMatch(packages = setOf(PACKAGE))
    override val priority = LivePriority.OVER_CLOCK
    /** The arrow lives in the classic layout, even when the extras carry the words. */
    override val readsLayout = true
    override val options = listOf(
        WidgetOption.Toggle("eta", "Arrival time", default = true, summary = "Show when you'll arrive"),
        WidgetOption.Toggle("bar", "Trip progress", default = true, summary = "A thin bar for how much of the trip is behind you"),
    )

    /**
     * The longest distance left seen for each trip (by notification key): the trip's length,
     * near enough, for the bar — Maps never says how long the whole route is. Kept small.
     */
    private val longest = LinkedHashMap<String, Double>()

    override fun parse(n: NotificationSnapshot, settings: WidgetSettings): State? {
        val ids = n.remoteById
        var distance: Pair<String, String>? = null
        var instruction = ""
        var summary: Summary? = null

        // The named views first: they are surest.
        ids["nav_title"]?.let { distance = distanceOf(it) }
        ids["nav_description"]?.let { instruction = it }
        (ids["nav_time"] ?: ids["header_text"])?.let { summary = summaryOf(it) }
        if (distance == null) (ids["lockscreen_directions"])?.let { joined ->
            splitLead(joined)?.let { (d, rest) -> distance = d; if (instruction.isEmpty()) instruction = rest }
        }
        if (instruction.isEmpty()) ids["lockscreen_oneliner"]?.let { instruction = it }

        // Then every line, by what it looks like.
        for (line in n.lines) {
            if (distance == null) {
                distanceOf(line)?.let { distance = it; continue }
                splitLead(line)?.let { (d, rest) -> distance = d; if (instruction.isEmpty()) instruction = rest; continue }
            }
            if (summary == null) summaryOf(line)?.let { summary = it; continue }
            if (instruction.isEmpty() && !looksLikeDistance(line) && summaryOf(line) == null && line.length > 1) instruction = line
        }
        // Not a navigation (Maps' other notifications: location sharing, offline maps).
        if (distance == null && summary == null) return null

        val d = distance
        val s = summary
        val progress = when {
            n.progressMax > 0 -> (n.progress.toFloat() / n.progressMax).coerceIn(0f, 1f)
            s?.distanceMeters != null -> {
                val left = s.distanceMeters
                val total = maxOf(longest[n.key] ?: 0.0, left)
                longest.remove(n.key)
                longest[n.key] = total
                while (longest.size > 8) longest.remove(longest.keys.first())
                if (total > 0.0) (1.0 - left / total).toFloat().coerceIn(0f, 1f) else null
            }
            else -> null
        }
        return State(
            distance = d?.first,
            unit = d?.second.orEmpty(),
            instruction = instruction.trim(),
            timeLeft = s?.time.orEmpty(),
            distanceLeft = s?.distance.orEmpty(),
            eta = s?.eta.orEmpty(),
            progress = progress,
            arrow = n.remoteIconPath,
            rerouting = d == null,
        )
    }

    override fun card(state: State, n: NotificationSnapshot, settings: WidgetSettings): LiveCard {
        val quiet = listOfNotNull(
            state.timeLeft.ifBlank { null },
            state.distanceLeft.ifBlank { null },
            state.eta.takeIf { it.isNotBlank() && settings.bool("eta") },
        ).joinToString(" · ")
        return LiveCard(
            source = id,
            big = state.distance ?: "…",
            unit = state.unit,
            headline = state.instruction,
            secondary = quiet,
            busy = state.rerouting,
            progress = if (settings.bool("bar")) state.progress ?: -1f else -1f,
            hero = state.arrow,
            heroMono = true,
            accent = MAPS_GREEN,
            priority = priority,
        )
    }

    /** A summary line, taken apart. */
    data class Summary(val time: String, val distance: String, val eta: String, val distanceMeters: Double?)

    companion object {
        const val ID = "maps.navigation"
        const val PACKAGE = "com.google.android.apps.maps"
        /** Maps' navigation green. */
        const val MAPS_GREEN = 0xFF1E8E3E.toInt()

        /** A number: 350 · 1,2 · 0.2 · ½ is not used by Maps. */
        private const val NUM = """\d+(?:[.,]\d+)?"""

        /** The units, longest first so "km" is not read as "m"; Chinese ones in both scripts. */
        private val UNITS = listOf(
            "公里", "千米", "英里", "英尺", "米", "码", "碼",
            "km", "mi", "ft", "yd", "m",
        )
        private val UNIT = UNITS.joinToString("|") { Regex.escape(it) }

        /** A whole line that is a distance: "350 m", "1,2 km", "350 米", "350米". */
        private val DISTANCE = Regex("""^\s*($NUM)\s*($UNIT)\.?\s*$""", RegexOption.IGNORE_CASE)

        /** A distance at the start of a longer line, then the rest: "350 m · Turn left", "350米后左转". */
        private val LEAD = Regex("""^\s*($NUM)\s*($UNIT)(?:\s*[·•|–—-]\s*|\s+|(?<=[米里码碼])后?)(.+)$""", RegexOption.IGNORE_CASE)

        /** A clock time: 10:42, 10.42, 22:05, 10:42 PM, 上午10:42, 下午 3:05. */
        private val CLOCK = Regex("""(?:(上午|下午|早上|晚上)\s*)?(\d{1,2}[:.]\d{2})(?:\s*([AaPp]\.?\s?[Mm]\.?))?""")

        /** What is left: "12 min", "1 hr 5 min", "1 h 5 min", "1 t 5 min" (nb), "12 分钟", "1小时5分钟". */
        private val DURATION = Regex(
            """(\d+\s*(?:hr|hrs|h|t|time|timer|小时|小時|分钟|分鐘|分)\s*)?(\d+\s*(?:min|mins|minutter|minutt|分钟|分鐘|分))|\d+\s*(?:hr|hrs|h|t|time|timer|小时|小時)""",
            RegexOption.IGNORE_CASE,
        )

        /** The summary's parts are split on a dot or a bar with space round it. */
        private val SEP = Regex("""\s*[·•|]\s*|\s+[–—-]\s+""")

        /** "ETA", "arrival", "ankomst", "到达", "抵达", "預計" and their kin, dropped from the arrival part. */
        private val ARRIVAL_WORDS = Regex("""\b(ETA|arrival|arrive|ankomst|ankommer|fremme)\b|预计|預計|到达|到達|抵达|抵達|到""", RegexOption.IGNORE_CASE)

        internal fun distanceOf(line: String): Pair<String, String>? =
            DISTANCE.find(line)?.let { m -> m.groupValues[1] to normalUnit(m.groupValues[2]) }

        private fun looksLikeDistance(line: String) = DISTANCE.containsMatchIn(line)

        internal fun splitLead(line: String): Pair<Pair<String, String>, String>? {
            if (CLOCK.containsMatchIn(line) && SEP.split(line).size >= 3) return null // a summary, not a direction
            val m = LEAD.find(line) ?: return null
            val rest = m.groupValues[3].trim().trimStart('·', '•', '|', '-', '–', '—').trim()
            if (rest.isEmpty()) return null
            return (m.groupValues[1] to normalUnit(m.groupValues[2])) to rest
        }

        /**
         * A summary line ("12 min · 4.2 km · 10:42 ETA", "12 分钟 · 4.2 公里 · 上午10:42 到达",
         * "1 t 5 min · 98 km · ankomst 11:47"), or null if this line is not one: it needs a
         * duration or a clock time, and at least two of the three parts.
         */
        internal fun summaryOf(line: String): Summary? {
            val parts = SEP.split(line.trim()).map { it.trim() }.filter { it.isNotEmpty() }
            var time = ""; var distance = ""; var eta = ""; var meters: Double? = null
            for (p in parts) {
                when {
                    time.isEmpty() && DURATION.matches(p.replace(ARRIVAL_WORDS, "").trim()) -> time = p
                    distance.isEmpty() && DISTANCE.matches(p) -> { distance = p; meters = metersOf(p) }
                    eta.isEmpty() && CLOCK.containsMatchIn(p) -> eta = clockOf(p)
                }
            }
            val found = listOf(time, distance, eta).count { it.isNotEmpty() }
            if (found < 2 || (time.isEmpty() && eta.isEmpty())) return null
            return Summary(time, distance, eta, meters)
        }

        /** The clock time in [part], with its AM/PM (Latin or Chinese) and without "ETA". */
        private fun clockOf(part: String): String {
            val m = CLOCK.find(part) ?: return part.replace(ARRIVAL_WORDS, "").trim()
            val zh = m.groupValues[1]
            val latin = m.groupValues[3].replace(".", "").replace(" ", "").uppercase()
            return when {
                zh.isNotEmpty() -> zh + m.groupValues[2]
                latin.isNotEmpty() -> m.groupValues[2] + " " + latin
                else -> m.groupValues[2]
            }
        }

        private fun normalUnit(u: String): String = when (u.lowercase()) {
            "米" -> "m"
            "公里", "千米" -> "km"
            "英里" -> "mi"
            "英尺" -> "ft"
            "码", "碼" -> "yd"
            else -> u.lowercase()
        }

        /** A distance in metres, for the bar: "4.2 km", "1,2 km", "800 m", "2.5 mi", "900 ft". */
        internal fun metersOf(p: String): Double? {
            val m = DISTANCE.find(p) ?: return null
            val v = m.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
            return v * when (normalUnit(m.groupValues[2])) {
                "km" -> 1000.0
                "mi" -> 1609.344
                "ft" -> 0.3048
                "yd" -> 0.9144
                else -> 1.0
            }
        }
    }
}
