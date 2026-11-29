package dev.kb896.aiusage.rear

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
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
 *       Action        Action        Action
 *                    ───
 *
 * A big figure with its unit small beside it, a thin bar, the line it is about, a quieter
 * line, the picture on the right, the notification's buttons evenly along the bottom, and
 * a green — the accent's — glow rising from the bottom right, all on true black.
 *
 * The time pill is NOT drawn here: the live panel already carries the panel's own clock in
 * that corner, and it morphs there from the clock page (drawLiveClock). Two clocks in one
 * corner would be one too many.
 *
 * Pure drawing, no state but paints, so a JVM render test can draw it at panel size.
 */
class LiveCardPainter(private val face: Typeface) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val hits = ArrayList<RectF>()

    /** Whether the last card drawn has something that moves (its spinner). */
    var animating = false
        private set

    /**
     * [card] on the page whose top is at [top]. [hero] the picture for the right (the card's
     * own, or the notification's large icon); [accent] the card's colour where it has none;
     * [actions] the buttons' words. Returns each button's rect, in [actions]' order.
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
    ): List<RectF> {
        val w = Panel.WIDTH.toFloat()
        val h = Panel.HEIGHT.toFloat()
        val tint = (if (card.accent != 0) card.accent else accent).let { if (it == 0) DEFAULT_ACCENT else it } or OPAQUE
        val left = Panel.CUTOUT_RIGHT + NativeKit.CUTOUT_GAP
        val right = w - NativeKit.EDGE
        animating = false

        // ---- the ground: black, and the accent's light rising from the bottom right ----
        paint.shader = null
        paint.style = Paint.Style.FILL
        paint.color = NativeKit.BLACK
        canvas.drawRect(0f, top, w, top + h, paint)
        // Two glows, not one: a wide low one for the colour of the whole card, a tighter one
        // behind the picture so it stands in light — the reference's car sits in a pool.
        NativeKit.glow(canvas, w * 0.80f, top + h * 1.0f, h * 1.15f, tint, 0.68f, paint)
        NativeKit.glow(canvas, w * 0.74f, top + h * 0.62f, h * 0.48f, tint, 0.30f, paint)
        // And a darkening over the left, so the words keep their contrast whatever the light does.
        paint.shader = LinearGradient(left, 0f, left + 360f, 0f, NativeKit.alpha(NativeKit.BLACK, 0x66), 0, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, top, left + 360f, top + h, paint)
        paint.shader = null

        // ---- the figure and its unit ----
        val bigBase = top + BIG_BASELINE
        NativeKit.weigh(text, face, 560)
        text.textSize = BIG
        text.color = NativeKit.WHITE
        val bigW = NativeKit.fadeText(canvas, card.big, left, bigBase, TEXT_MAX - 90f, text)
        if (card.unit.isNotBlank()) {
            NativeKit.weigh(text, face, 500)
            text.textSize = UNIT
            text.color = NativeKit.alpha(NativeKit.WHITE, 0xCC)
            canvas.drawText(card.unit, left + bigW + 10f, bigBase, text)
        }

        // ---- the bar: thin, as long as the figure is wide at least ----
        var y = bigBase + BAR_GAP
        if (card.progress >= 0f) {
            val barW = BAR_W
            rect.set(left, y, left + barW, y + BAR_H)
            paint.color = NativeKit.alpha(NativeKit.WHITE, 0x2E)
            canvas.drawRoundRect(rect, BAR_H / 2f, BAR_H / 2f, paint)
            rect.right = left + barW * card.progress.coerceIn(0f, 1f)
            if (rect.width() > BAR_H) {
                paint.color = tint
                canvas.drawRoundRect(rect, BAR_H / 2f, BAR_H / 2f, paint)
            }
            y += BAR_H
        }

        // ---- the headline and the quiet line ----
        // Beside the picture when there is one; across the card when there is not.
        val hasHero = hero != null && hero.width > 0 && hero.height > 0
        val heroLeft = right - HERO_W
        val textMax = if (hasHero) minOf(TEXT_MAX, heroLeft - left - 16f) else right - left - 20f
        if (card.headline.isNotBlank()) {
            y += HEADLINE_GAP
            NativeKit.weigh(text, face, 560)
            text.textSize = HEADLINE
            text.color = NativeKit.alpha(NativeKit.WHITE, 0xF2)
            for (line in lines(card.headline, textMax, 2)) {
                NativeKit.fadeText(canvas, line, left, y, textMax, text)
                y += HEADLINE * 1.22f
            }
            y -= HEADLINE * 1.22f
        }
        if (card.secondary.isNotBlank() || card.busy) {
            y += SECONDARY_GAP
            NativeKit.weigh(text, face, 450)
            text.textSize = SECONDARY
            text.color = NativeKit.alpha(NativeKit.WHITE, 0xB3)
            val sw = NativeKit.fadeText(canvas, card.secondary, left, y, textMax - 40f, text)
            if (card.busy) {
                NativeKit.spinner(canvas, left + sw + 22f, y - SECONDARY * 0.36f, SECONDARY * 0.36f, frameMs, text.color, paint)
                animating = true
            }
        }

        // ---- the picture, in the light ----
        if (hasHero && hero != null) {
            val box = RectF(heroLeft, top + HERO_TOP, right, top + HERO_BOTTOM)
            val k = minOf(box.width() / hero.width, box.height() / hero.height)
            val dw = hero.width * k; val dh = hero.height * k
            // An arrow stands in the middle of its box; a photograph sits on the floor of it.
            val dx = box.centerX() - dw / 2f
            val dy = if (card.heroMono) box.centerY() - dh / 2f else box.bottom - dh
            rect.set(dx, dy, dx + dw, dy + dh)
            paint.colorFilter = if (card.heroMono) PorterDuffColorFilter(NativeKit.WHITE, PorterDuff.Mode.SRC_IN) else null
            canvas.drawBitmap(hero, null, rect, paint)
            paint.colorFilter = null
        }

        // ---- the buttons, evenly along the bottom ----
        hits.clear()
        if (actions.isNotEmpty()) {
            val n = actions.size.coerceAtMost(MAX_ACTIONS)
            val slot = (right - left) / n
            NativeKit.weigh(text, face, 560)
            text.textSize = ACTION
            text.textAlign = Paint.Align.CENTER
            for (i in 0 until n) {
                val cx = left + slot * (i + 0.5f)
                val cy = top + h - ACTION_BOTTOM
                val hit = RectF(left + slot * i, cy - ACTION_HIT / 2f, left + slot * (i + 1), cy + ACTION_HIT / 2f)
                if (i == pressed) {
                    rect.set(cx - slot * 0.42f, cy - ACTION_PILL / 2f, cx + slot * 0.42f, cy + ACTION_PILL / 2f)
                    paint.color = NativeKit.alpha(NativeKit.WHITE, 0x29)
                    canvas.drawRoundRect(rect, ACTION_PILL / 2f, ACTION_PILL / 2f, paint)
                }
                text.color = NativeKit.alpha(NativeKit.WHITE, 0xE6)
                val label = clip(actions[i], slot - 24f)
                canvas.drawText(label, cx, cy + NativeKit.capHeight(text) / 2f, text)
                hits += hit
            }
            text.textAlign = Paint.Align.LEFT
        }

        // ---- the home bar ----
        paint.color = NativeKit.alpha(NativeKit.WHITE, 0x59)
        val mid = (Panel.CUTOUT_RIGHT + w) / 2f
        rect.set(mid - HOME_W / 2f, top + h - HOME_BOTTOM - HOME_H, mid + HOME_W / 2f, top + h - HOME_BOTTOM)
        canvas.drawRoundRect(rect, HOME_H / 2f, HOME_H / 2f, paint)
        return hits.toList()
    }

    /** [s] as up to [max] lines of [width], broken at spaces; the last line keeps the rest (it fades). */
    private fun lines(s: String, width: Float, max: Int): List<String> {
        val words = s.trim().split(Regex("\\s+"))
        val out = ArrayList<String>()
        var line = ""
        for ((i, word) in words.withIndex()) {
            val next = if (line.isEmpty()) word else "$line $word"
            if (text.measureText(next) <= width || line.isEmpty()) { line = next; continue }
            out += line
            if (out.size == max - 1) { out += words.drop(i).joinToString(" "); return out }
            line = word
        }
        if (line.isNotEmpty()) out += line
        return out
    }

    /** A button's word, shortened at a character boundary if it must be: short words, rarely needed. */
    private fun clip(s: String, width: Float): String {
        if (text.measureText(s) <= width) return s
        var end = s.length
        while (end > 1 && text.measureText(s, 0, end) + text.measureText("…") > width) end--
        return s.substring(0, end).trimEnd() + "…"
    }

    companion object {
        const val DEFAULT_ACCENT = 0xFF3DDC84.toInt()
        private const val OPAQUE = 0xFF shl 24

        const val BIG = 76f
        const val UNIT = 34f
        const val BIG_BASELINE = 112f
        const val BAR_GAP = 18f
        const val BAR_W = 190f
        const val BAR_H = 6f
        const val HEADLINE = 32f
        const val HEADLINE_GAP = 48f
        const val SECONDARY = 26f
        const val SECONDARY_GAP = 40f
        const val TEXT_MAX = 420f
        const val HERO_W = 230f
        const val HERO_TOP = 150f
        const val HERO_BOTTOM = 430f
        const val ACTION = 26f
        const val ACTION_BOTTOM = 66f
        const val ACTION_HIT = 76f
        const val ACTION_PILL = 52f
        const val MAX_ACTIONS = 4
        const val HOME_W = 64f
        const val HOME_H = 5f
        const val HOME_BOTTOM = 12f
    }
}
