package dev.kb896.aiusage.rear

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import dev.kb896.aiusage.Panel
import dev.kb896.aiusage.widget.LiveCard

/**
 * An integration's live card (widget.LiveCard), laid out as the reference's car card:
 *
 *     560 km                                  [08:16]
 *     ━━━━━━━━
 *     Turn left onto Karl Johans gate
 *     4 min left ◌                     [ hero ]
 *
 *        ( ✕ )          ( ⏸ )          ( ⋯ )
 *                    ───
 *
 * A big figure with its unit small beside it, a thin bar, the line it is about, a quieter
 * line, the picture on the right, the notification's buttons as a row of round icon buttons
 * along the bottom, the time in its pill, and the accent's glow rising on true black.
 *
 * EVERY LINE OF WORDS IS FITTED to the column left of the picture (NativeKit.fitText):
 * wrapped, then faded at the column's edge, never run under the picture nor cut through a
 * glyph. The column is measured from the picture's box, not guessed.
 *
 * Pure drawing, no state but paints, so a JVM render test can draw it at panel size.
 */
class LiveCardPainter(private val face: Typeface) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val path = Path()
    private val hits = ArrayList<RectF>()

    /** Whether the last card drawn has something that moves (its spinner). */
    var animating = false
        private set

    /**
     * [card] on the page whose top is at [top]. [hero] the picture for the right (the card's
     * own, or the notification's large icon); [accent] the card's colour where it has none;
     * [actions] the buttons' words and [icons] their pictures where they have them (same
     * order; a missing one is drawn from the word, or set as the word); [time] the pill's
     * text, or null for no pill. Returns each button's rect, in [actions]' order.
     */
    fun draw(
        canvas: Canvas,
        card: LiveCard,
        top: Float,
        hero: Bitmap?,
        accent: Int,
        actions: List<String>,
        frameMs: Long,
        pressed: Int = -1,
        time: String? = null,
        icons: List<Bitmap?> = emptyList(),
    ): List<RectF> {
        val w = Panel.WIDTH.toFloat()
        val h = Panel.HEIGHT.toFloat()
        val tint = (if (card.accent != 0) card.accent else accent).let { if (it == 0) DEFAULT_ACCENT else it } or OPAQUE
        val left = Panel.CUTOUT_RIGHT + NativeKit.CUTOUT_GAP
        val right = w - NativeKit.EDGE
        animating = false

        // ---- the ground: black, and the accent's light rising from the bottom right ----
        paint.shader = null
        paint.colorFilter = null
        paint.style = Paint.Style.FILL
        paint.color = NativeKit.BLACK
        canvas.drawRect(0f, top, w, top + h, paint)
        // Two glows, not one: a wide low one for the colour of the whole card, a tighter one
        // behind the picture so it stands in light — the reference's car sits in a pool.
        NativeKit.glow(canvas, w * 0.80f, top + h * 1.0f, h * 1.15f, tint, 0.68f, paint)
        NativeKit.glow(canvas, w * 0.76f, top + h * 0.56f, h * 0.46f, tint, 0.30f, paint)
        // And a darkening over the left, so the words keep their contrast whatever the light does.
        paint.shader = LinearGradient(left, 0f, left + 360f, 0f, NativeKit.alpha(NativeKit.BLACK, 0x66), 0, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, top, left + 360f, top + h, paint)
        paint.shader = null

        // ---- the time, in its pill ----
        var pillLeft = right
        if (time != null) {
            NativeKit.weigh(text, face, 560)
            pillLeft = NativeKit.timePill(canvas, time, right, top + NativeKit.EDGE, text)
        }

        // ---- where the words may go: left of the picture, and clear of the pill ----
        val hasHero = hero != null && hero.width > 0 && hero.height > 0
        val heroBox = RectF(right - HERO_W, top + HERO_TOP, right, top + HERO_BOTTOM)
        val column = (if (hasHero) heroBox.left - HERO_GAP else right) - left

        // ---- the figure and its unit ----
        val bigBase = top + BIG_BASELINE
        NativeKit.weigh(text, face, 560)
        text.textSize = BIG
        text.color = NativeKit.WHITE
        val bigRoom = minOf(column, pillLeft - 24f - left) - (if (card.unit.isNotBlank()) 90f else 0f)
        val bigW = NativeKit.fadeText(canvas, card.big, left, bigBase, bigRoom, text)
        if (card.unit.isNotBlank()) {
            NativeKit.weigh(text, face, 500)
            text.textSize = UNIT
            text.color = NativeKit.alpha(NativeKit.WHITE, 0xCC)
            canvas.drawText(card.unit, left + bigW + 10f, bigBase, text)
        }

        // ---- the bar: thin, with room above and below it ----
        var y = bigBase + BAR_GAP
        if (card.progress >= 0f) {
            val barW = minOf(BAR_W, column)
            rect.set(left, y, left + barW, y + BAR_H)
            paint.color = NativeKit.alpha(NativeKit.WHITE, 0x2E)
            canvas.drawRoundRect(rect, BAR_H / 2f, BAR_H / 2f, paint)
            rect.right = left + barW * card.progress.coerceIn(0f, 1f)
            if (rect.width() > BAR_H) {
                paint.color = tint
                canvas.drawRoundRect(rect, BAR_H / 2f, BAR_H / 2f, paint)
            }
        }
        y += BAR_H

        // ---- the headline and the quiet line, fitted to the column ----
        if (card.headline.isNotBlank()) {
            y += HEADLINE_GAP
            NativeKit.weigh(text, face, 560)
            text.textSize = HEADLINE
            text.color = NativeKit.alpha(NativeKit.WHITE, 0xF2)
            val n = NativeKit.fitText(canvas, card.headline, left, y, column, 2, HEADLINE_STEP, text)
            y += (n - 1) * HEADLINE_STEP
        }
        if (card.secondary.isNotBlank() || card.busy) {
            y += SECONDARY_GAP
            NativeKit.weigh(text, face, 450)
            text.textSize = SECONDARY
            text.color = NativeKit.alpha(NativeKit.WHITE, 0xB3)
            val spin = if (card.busy) SECONDARY * 1.4f else 0f
            val lines = NativeKit.wrap(card.secondary, column - spin, 2) { text.measureText(it) }
            for ((i, line) in lines.withIndex()) NativeKit.fadeText(canvas, line, left, y + i * SECONDARY_STEP, column - spin, text)
            if (card.busy) {
                val last = lines.lastOrNull().orEmpty()
                val lw = minOf(text.measureText(last), column - spin)
                val ly = y + (lines.size - 1).coerceAtLeast(0) * SECONDARY_STEP
                NativeKit.spinner(canvas, left + lw + (if (last.isEmpty()) SECONDARY * 0.4f else 22f), ly - SECONDARY * 0.36f, SECONDARY * 0.36f, frameMs, text.color, paint)
                animating = true
            }
        }

        // ---- the picture, in the light ----
        if (hasHero && hero != null) {
            val k = minOf(heroBox.width() / hero.width, heroBox.height() / hero.height)
            val dw = hero.width * k; val dh = hero.height * k
            // An arrow stands in the middle of its box; a photograph sits on the floor of it.
            val dx = heroBox.centerX() - dw / 2f
            val dy = if (card.heroMono) heroBox.centerY() - dh / 2f else heroBox.bottom - dh
            rect.set(dx, dy, dx + dw, dy + dh)
            paint.colorFilter = if (card.heroMono) PorterDuffColorFilter(NativeKit.WHITE, PorterDuff.Mode.SRC_IN) else null
            // Opaque: the paint still carries whatever the bar's track left on it.
            paint.color = NativeKit.WHITE
            canvas.drawBitmap(hero, null, rect, paint)
            paint.colorFilter = null
        }

        // ---- the buttons: round, icons, evenly along the bottom; one alone in the middle ----
        hits.clear()
        val n = actions.size.coerceAtMost(MAX_ACTIONS)
        if (n > 0) {
            val cy = top + h - ACTION_BOTTOM
            val slot = (right - left) / n
            for (i in 0 until n) {
                val cx = if (n == 1) (left + right) / 2f else left + slot * (i + 0.5f)
                val icon = icons.getOrNull(i)
                val glyph = if (icon == null) Glyph.of(actions[i]) else null
                val down = i == pressed
                if (icon != null || glyph != null) {
                    paint.color = NativeKit.alpha(NativeKit.WHITE, if (down) 0x3D else 0x1F)
                    canvas.drawCircle(cx, cy, ACTION_R, paint)
                    if (icon != null) {
                        val s = ACTION_ICON / maxOf(icon.width, icon.height)
                        rect.set(cx - icon.width * s / 2f, cy - icon.height * s / 2f, cx + icon.width * s / 2f, cy + icon.height * s / 2f)
                        paint.colorFilter = PorterDuffColorFilter(NativeKit.WHITE, PorterDuff.Mode.SRC_IN)
                        paint.color = NativeKit.WHITE
                        canvas.drawBitmap(icon, null, rect, paint)
                        paint.colorFilter = null
                    } else glyph(canvas, glyph!!, cx, cy)
                    hits += RectF(cx - ACTION_HIT, cy - ACTION_HIT, cx + ACTION_HIT, cy + ACTION_HIT)
                } else {
                    // No picture and no glyph for its word: the word itself, in a pill of the
                    // same height as the round buttons, fitted to its share of the row.
                    NativeKit.weigh(text, face, 560)
                    text.textSize = ACTION_TEXT
                    val room = minOf(slot, LABEL_MAX) - ACTION_R
                    val label = actions[i].trim()
                    val tw = minOf(text.measureText(label), room)
                    rect.set(cx - tw / 2f - ACTION_R * 0.7f, cy - ACTION_R, cx + tw / 2f + ACTION_R * 0.7f, cy + ACTION_R)
                    paint.color = NativeKit.alpha(NativeKit.WHITE, if (down) 0x3D else 0x1F)
                    canvas.drawRoundRect(rect, ACTION_R, ACTION_R, paint)
                    text.color = NativeKit.alpha(NativeKit.WHITE, 0xF2)
                    NativeKit.fadeText(canvas, label, cx - tw / 2f, cy + NativeKit.capHeight(text) / 2f, room, text)
                    hits += RectF(rect.left - 8f, cy - ACTION_HIT, rect.right + 8f, cy + ACTION_HIT)
                }
            }
        }

        // ---- the home bar ----
        paint.color = NativeKit.alpha(NativeKit.WHITE, 0x59)
        val mid = (Panel.CUTOUT_RIGHT + w) / 2f
        rect.set(mid - HOME_W / 2f, top + h - HOME_BOTTOM - HOME_H, mid + HOME_W / 2f, top + h - HOME_BOTTOM)
        canvas.drawRoundRect(rect, HOME_H / 2f, HOME_H / 2f, paint)
        return hits.toList()
    }

    /**
     * The few buttons drawn from their word when the app gave no picture: the ones live
     * activities have. Their words in English, Norwegian and Chinese, as Glyph.of reads them.
     */
    enum class Glyph {
        CLOSE, PAUSE, PLAY, CALL, MESSAGE;

        companion object {
            private val WORDS = listOf(
                CLOSE to Regex("exit|stop|end|cancel|close|dismiss|avslutt|stopp|avbryt|lukk|退出|结束|結束|停止|取消|关闭|關閉", RegexOption.IGNORE_CASE),
                PAUSE to Regex("pause|mute|demp|暂停|暫停|静音", RegexOption.IGNORE_CASE),
                PLAY to Regex("resume|play|start|continue|fortsett|继续|繼續|开始|開始", RegexOption.IGNORE_CASE),
                CALL to Regex("call|ring|phone|电话|電話|致电|呼叫", RegexOption.IGNORE_CASE),
                MESSAGE to Regex("message|chat|reply|text|melding|svar|消息|訊息|回复|回覆", RegexOption.IGNORE_CASE),
            )

            /** The glyph for a button called [word], or null for a word it does not know. */
            fun of(word: String): Glyph? = WORDS.firstOrNull { it.second.containsMatchIn(word) }?.first
        }
    }

    private val handset: Path by lazy {
        androidx.core.graphics.PathParser.createPathFromPathData(
            "M6.62,10.79c1.44,2.83 3.76,5.14 6.59,6.59l2.2,-2.2c0.27,-0.27 0.67,-0.36 1.02,-0.24 1.12,0.37 2.33,0.57 3.57,0.57 0.55,0 1,0.45 1,1V20c0,0.55 -0.45,1 -1,1 -9.39,0 -17,-7.61 -17,-17 0,-0.55 0.45,-1 1,-1h3.5c0.55,0 1,0.45 1,1 0,1.25 0.2,2.45 0.57,3.57 0.11,0.35 0.03,0.74 -0.25,1.02l-2.2,2.2z",
        )
    }

    private fun glyph(canvas: Canvas, g: Glyph, cx: Float, cy: Float) {
        val u = ACTION_ICON / 2f
        paint.color = NativeKit.WHITE
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
        paint.strokeWidth = u * 0.22f
        when (g) {
            Glyph.CLOSE -> {
                canvas.drawLine(cx - u * 0.6f, cy - u * 0.6f, cx + u * 0.6f, cy + u * 0.6f, paint)
                canvas.drawLine(cx + u * 0.6f, cy - u * 0.6f, cx - u * 0.6f, cy + u * 0.6f, paint)
            }
            Glyph.PAUSE -> {
                canvas.drawLine(cx - u * 0.35f, cy - u * 0.65f, cx - u * 0.35f, cy + u * 0.65f, paint)
                canvas.drawLine(cx + u * 0.35f, cy - u * 0.65f, cx + u * 0.35f, cy + u * 0.65f, paint)
            }
            Glyph.PLAY -> {
                paint.style = Paint.Style.FILL_AND_STROKE
                path.reset()
                path.moveTo(cx - u * 0.45f, cy - u * 0.65f); path.lineTo(cx + u * 0.65f, cy); path.lineTo(cx - u * 0.45f, cy + u * 0.65f); path.close()
                canvas.drawPath(path, paint)
            }
            Glyph.CALL -> {
                // A handset: Material's "call" outline (Apache 2.0), on its 24-unit grid.
                paint.style = Paint.Style.FILL
                canvas.save()
                val k = u * 2.1f / 24f
                canvas.translate(cx - 12f * k, cy - 12f * k)
                canvas.scale(k, k)
                canvas.drawPath(handset, paint)
                canvas.restore()
            }
            Glyph.MESSAGE -> {
                rect.set(cx - u * 0.7f, cy - u * 0.55f, cx + u * 0.7f, cy + u * 0.35f)
                canvas.drawRoundRect(rect, u * 0.3f, u * 0.3f, paint)
                canvas.drawLine(cx - u * 0.25f, cy + u * 0.35f, cx - u * 0.5f, cy + u * 0.7f, paint)
            }
        }
        paint.style = Paint.Style.FILL
    }

    companion object {
        const val DEFAULT_ACCENT = 0xFF3DDC84.toInt()
        private const val OPAQUE = 0xFF shl 24

        const val BIG = 76f
        const val UNIT = 34f
        const val BIG_BASELINE = 118f
        const val BAR_GAP = 28f
        const val BAR_W = 210f
        const val BAR_H = 6f
        const val HEADLINE = 32f
        const val HEADLINE_STEP = 40f
        const val HEADLINE_GAP = 56f
        const val SECONDARY = 26f
        const val SECONDARY_STEP = 33f
        const val SECONDARY_GAP = 46f
        const val HERO_W = 210f
        const val HERO_GAP = 28f
        const val HERO_TOP = 110f
        const val HERO_BOTTOM = 400f
        const val ACTION_R = 34f
        const val ACTION_ICON = 34f
        const val ACTION_HIT = 46f
        const val ACTION_TEXT = 24f
        const val ACTION_BOTTOM = 84f
        const val LABEL_MAX = 300f
        const val MAX_ACTIONS = 4
        const val HOME_W = 64f
        const val HOME_H = 5f
        const val HOME_BOTTOM = 12f
    }
}
