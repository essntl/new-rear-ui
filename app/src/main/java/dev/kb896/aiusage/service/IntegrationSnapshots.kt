package dev.kb896.aiusage.service

import android.app.Notification
import android.content.Context
import android.service.notification.StatusBarNotification
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import dev.kb896.aiusage.widget.IntegrationRegistry
import dev.kb896.aiusage.widget.LiveCard
import dev.kb896.aiusage.widget.NotificationSnapshot
import dev.kb896.aiusage.widget.WidgetsConfig

/**
 * The real notification, as an integration reads it (widget.NotificationSnapshot): the one
 * place that touches Android's notification types, so every integration's parser stays
 * pure and can be tested on fixtures.
 *
 * TWO WAYS APPS SAY THINGS. Most fill in the extras — a title, a text — and those are read
 * directly. Some draw their notification themselves with a RemoteViews layout and leave
 * the extras thin; for those the layout is inflated, off screen, and the words in it are
 * collected in the order they are laid out ([remoteTexts]). Only when the extras say too
 * little to be read, because inflating another app's layout costs a few milliseconds and a
 * navigation notification updates every second.
 */
object IntegrationSnapshots {

    private const val TAG = "IntegrationSnapshots"

    /** [sbn] read by the first enabled integration that understands it; null for none. */
    fun card(context: Context, sbn: StatusBarNotification, widgets: WidgetsConfig): LiveCard? {
        if (!IntegrationRegistry.wants(sbn.packageName)) return null
        if (IntegrationRegistry.readsLayout(sbn.packageName)) return IntegrationRegistry.read(of(context, sbn, withLayout = true), widgets)
        val first = of(context, sbn, withLayout = false)
        IntegrationRegistry.read(first, widgets)?.let { return it }
        // Nothing in the extras an integration could use: what the layout says, then.
        @Suppress("DEPRECATION")
        if (sbn.notification.contentView == null && sbn.notification.bigContentView == null) return null
        return IntegrationRegistry.read(of(context, sbn, withLayout = true), widgets)
    }

    fun of(context: Context, sbn: StatusBarNotification, withLayout: Boolean): NotificationSnapshot {
        val n = sbn.notification
        val e = n.extras
        fun text(key: String) = e.getCharSequence(key)?.toString().orEmpty()
        val known = setOf(
            Notification.EXTRA_TITLE, Notification.EXTRA_TEXT, Notification.EXTRA_SUB_TEXT,
            Notification.EXTRA_BIG_TEXT, Notification.EXTRA_INFO_TEXT,
        )
        // Everything else that is words or a number, as words: what an app keeps in keys of
        // its own. Not bundles, bitmaps or parcelables — nothing a parser could read anyway.
        val rest = HashMap<String, String>()
        for (key in e.keySet()) {
            if (key in known) continue
            @Suppress("DEPRECATION")
            when (val v = runCatching { e.get(key) }.getOrNull()) {
                is CharSequence -> rest[key] = v.toString()
                is Number, is Boolean -> rest[key] = v.toString()
                is Array<*> -> if (v.all { it is CharSequence }) rest[key] = v.joinToString("\n")
            }
        }
        val layout = if (withLayout) layout(context, sbn) else null
        return NotificationSnapshot(
            pkg = sbn.packageName,
            key = sbn.key,
            channelId = n.channelId,
            category = n.category,
            ongoing = sbn.isOngoing,
            title = text(Notification.EXTRA_TITLE),
            text = text(Notification.EXTRA_TEXT),
            subText = text(Notification.EXTRA_SUB_TEXT),
            bigText = text(Notification.EXTRA_BIG_TEXT),
            infoText = text(Notification.EXTRA_INFO_TEXT),
            progress = e.getInt(Notification.EXTRA_PROGRESS, 0),
            progressMax = e.getInt(Notification.EXTRA_PROGRESS_MAX, 0),
            indeterminate = e.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false),
            whenMs = n.`when`,
            chronometer = e.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false),
            countDown = e.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN, false),
            color = n.color,
            actions = n.actions?.map { it.title?.toString().orEmpty() }.orEmpty(),
            extras = rest,
            remoteTexts = layout?.texts.orEmpty(),
            remoteById = layout?.byId.orEmpty(),
            remoteIconPath = layout?.icon.orEmpty(),
            readAtMs = System.currentTimeMillis(),
        )
    }

    /** What a notification's own layout holds: its words in order and by view id, and its first picture. */
    private class Layout(val texts: List<String>, val byId: Map<String, String>, val icon: String)

    /**
     * [sbn]'s own layout, inflated off screen with ITS app's resources (so its view ids have
     * their names: Maps' "nav_title", "nav_description", "nav_time"), read for its words and
     * its first picture — the turn's arrow, which Maps keeps there rather than in the large
     * icon. The big layout first, it says more. Null if it has none or it will not inflate
     * here: another app's layout may want what this process cannot reach.
     */
    private fun layout(context: Context, sbn: StatusBarNotification): Layout? = runCatching {
        val n = sbn.notification
        @Suppress("DEPRECATION")
        val rv = n.bigContentView ?: n.contentView ?: return null
        val app = context.createPackageContext(sbn.packageName, Context.CONTEXT_RESTRICTED)
        val view = rv.apply(app, FrameLayout(app))
        val texts = ArrayList<String>()
        val byId = LinkedHashMap<String, String>()
        var icon: android.graphics.Bitmap? = null
        fun walk(v: View) {
            if (v.visibility != View.VISIBLE) return
            val name = if (v.id != View.NO_ID) runCatching { app.resources.getResourceEntryName(v.id) }.getOrNull() else null
            if (v is TextView) v.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { t ->
                texts += t
                if (name != null) byId.putIfAbsent(name, t)
            }
            if (icon == null && v is android.widget.ImageView) {
                (v.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap?.takeIf { it.width > 8 && it.height > 8 }?.let { icon = it }
            }
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(view)
        val path = icon?.let { bmp ->
            val file = java.io.File(context.filesDir, "live-" + Integer.toHexString(sbn.key.hashCode()) + "-r.png")
            runCatching { file.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }; file.absolutePath }.getOrNull()
        }.orEmpty()
        Layout(texts, byId, path)
    }.getOrElse {
        Log.d(TAG, "could not read ${sbn.packageName}'s layout: ${it.message}")
        null
    }
}
