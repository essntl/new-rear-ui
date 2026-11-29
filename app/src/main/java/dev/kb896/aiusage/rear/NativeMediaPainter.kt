package dev.kb896.aiusage.rear

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import dev.kb896.aiusage.Panel

/**
 * The music page as HyperOS's own back screen draws it (the Spotify reference):
 *
 *     ┌────────┐                              [08:16]
 *     │  art   │
 *     └────────┘
 *     Xiaomi
 *     See Through The Noise
 *     ─────────────────────────────────────────
 *     ⏮                ⏸                      ⏭
 *
 * The cover as a rounded tile in the corner beside the cameras, the time in its pill, the
 * title in white over the artist in grey, a thin line for how far in, three clean glyphs —
 * and behind it all, the cover's own colour rising from the bottom into black.
 *
 * EVERYTHING CHANGES BY CROSSFADING, nothing cuts. A new track brings its cover, its colour
 * and its name in over the old ones (the cover's colour the slowest, as light changes); a
 * pause dims the light and the cover a little, and the glyph turns from bars to triangle.
 * Each is a value eased toward its target every frame, so a change that comes mid-change
 * turns from where it is rather than starting over.
 *
 * All the state is here and none of it is the panel's: RearDialView hands over what is
 * playing and draws this in place of the classic page (MediaStyle). Pure drawing on a
 * canvas, so the render tests draw it at the panel's size.
 */
class NativeMediaPainter(private val face: Typeface) {

    /** What is playing, as much as this page shows. [artKey] tells two covers apart cheaply. */
    data class Track(
        val title: String,
        val artist: String,
        val playing: Boolean,
        val art: Bitmap?,
        val artKey: String,
        /** 0..1 through the track, or null for none (a stream). */
        val progress: Float?,
    )

    /** Where the three buttons are this frame, in panel units: their centres and one band round them. */
    class Hits(val centres: FloatArray, val band: RectF)

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val path = Path()
    private val matrix = Matrix()

    // ---- what is eased ------------------------------------------------------------

    private var glowFrom = NO_ART_GLOW
    private var glowTo = NO_ART_GLOW
    private var glowAt = 0L

    private var artNow: Bitmap? = null
    private var artPrev: Bitmap? = null
    private var artKey: String? = null
    private var artAt = 0L

    private var nameNow = ""
    private var namePrev = ""
    private var nameAt = 0L

    /** 1 playing, 0 paused: eased, so the light and the glyph move together. */
    private var playT = 1f
    private var playTarget = 1f
    private var lastFrame = 0L

    private val palettes = HashMap<String, Int>()

    /** Whether the last frame had anything still moving. */
    var animating = false
        private set

    /** Whether the time pill is drawn (PanelConfig.mediaTimePill). */
    var timePill = true
    /** Whether the thin progress line is drawn (PanelConfig.mediaProgressLine). */
    var progressLine = true
    /** What is behind the page (NativeLook.mediaBackground): the cover's glow, black, or the cover blurred. */
    var background = dev.kb896.aiusage.widget.NativeLook.MEDIA_GLOW
    /** The cover tile's corner radius (NativeLook.corners). */
    var tileRadius = ART_RADIUS

    /**
     * One frame of the page, the panel's own origin at the canvas's. [alpha] the page's
     * presence (it fades in with the scroll); [time] what the pill says; [pressed] which
     * button is under a finger (-1 none) and [press] how far down it is, 0..1.
     */
    fun draw(
        canvas: Canvas,
        track: Track,
        frameMs: Long,
        time: String,
        alpha: Float = 1f,
        pressed: Int = -1,
        press: Float = 0f,
    ): Hits {
        animating = false
        retarget(track, frameMs)
        val w = Panel.WIDTH.toFloat()
        val h = Panel.HEIGHT.toFloat()
        val left = Panel.CUTOUT_RIGHT + NativeKit.CUTOUT_GAP
        val right = w - NativeKit.EDGE
        val a = (alpha.coerceIn(0f, 1f) * 255f).toInt()
        val layer = if (a < 255) canvas.saveLayerAlpha(0f, 0f, w, h, a) else -1

        // ---- the light ----------------------------------------------------------
        val glow = glowNow(frameMs)
        // From one cover's colour to the next the light dips through the middle, as a room's
        // does when a lamp is changed, rather than passing through the muddy mix of the two.
        val turning = ease(frameMs - glowAt, GLOW_MS)
        val dip = 1f - 0.4f * kotlin.math.sin(Math.PI * turning).toFloat() * (if (glowFrom != glowTo) 1f else 0f)
        // No cover, no colour to borrow: a quiet slate light, lower than a cover's, rather than a
        // grey wash that reads as muddy on the black.
        val lit = (0.55f + 0.45f * playT) * dip * (if (artNow == null) NO_ART_LIGHT else 1f)
        paint.shader = null
        paint.style = Paint.Style.FILL
        paint.color = NativeKit.BLACK
        canvas.drawRect(0f, 0f, w, h, paint)
        when (background) {
            dev.kb896.aiusage.widget.NativeLook.MEDIA_BLACK -> Unit
            dev.kb896.aiusage.widget.NativeLook.MEDIA_BLUR -> {
                // The cover itself, blurred to colour and shape and darkened under the words.
                val t = ease(frameMs - artAt, ART_MS)
                artPrev?.takeIf { t < 1f }?.let { blurred(canvas, it, w, h, ((1f - t) * 255 * lit).toInt()) }
                artNow?.let { blurred(canvas, it, w, h, (t * 255 * lit).toInt()) }
                paint.shader = LinearGradient(0f, 0f, 0f, h, NativeKit.alpha(NativeKit.BLACK, 0xB3), NativeKit.alpha(NativeKit.BLACK, 0x66), Shader.TileMode.CLAMP)
                canvas.drawRect(0f, 0f, w, h, paint)
                paint.shader = null
            }
            else -> {
                // A wash up from the bottom edge, then a wide pool in it a little left of centre,
                // then a dark band across the top so the cover tile and the pill sit on black.
                paint.shader = LinearGradient(0f, h, 0f, h * 0.30f,
                    NativeKit.alpha(glow, (0x8C * lit).toInt()), NativeKit.alpha(glow, 0), Shader.TileMode.CLAMP)
                canvas.drawRect(0f, 0f, w, h, paint)
                paint.shader = null
                NativeKit.glow(canvas, left + (right - left) * 0.42f, h * 1.08f, h * 0.95f, glow, 0.85f * lit, paint)
                NativeKit.glow(canvas, right - 40f, h * 0.95f, h * 0.55f, NativeKit.mix(glow, NativeKit.WHITE, 0.15f), 0.25f * lit, paint)
            }
        }

        // ---- the cover, a tile in the corner -------------------------------------
        rect.set(left, TOP, left + ART, TOP + ART)
        val artT = ease(frameMs - artAt, ART_MS)
        if (artT < 1f) animating = true
        val dim = 0.86f + 0.14f * playT
        artPrev?.takeIf { artT < 1f }?.let { tile(canvas, it, rect, ((1f - artT) * 255 * dim).toInt(), 1f) }
        if (artNow != null) tile(canvas, artNow!!, rect, (artT * 255 * dim).toInt(), 0.96f + 0.04f * artT)
        else noArt(canvas, rect, glow, (artT * 255).toInt())

        // ---- the time -----------------------------------------------------------
        if (timePill) NativeKit.timePill(canvas, time, right, TOP, text.also { NativeKit.weigh(it, face, 560) })

        // ---- the name -----------------------------------------------------------
        // OUT, THEN IN, overlapping only a little: two names drawn over each other at half
        // strength read as neither. The old one lifts away quickly; the new one rises in after.
        val since = frameMs - nameAt
        val outT = ease(since, (NAME_MS * 0.45f).toLong())
        val inT = ease(since - (NAME_MS * 0.3f).toLong(), (NAME_MS * 0.7f).toLong())
        if (inT < 1f) animating = true
        val max = right - left
        if (outT < 1f && namePrev.isNotEmpty()) name(canvas, namePrev, left, max, 1f - outT, -NAME_RISE * outT, frameMs, nameAt - NAME_MS * 4)
        name(canvas, nameNow, left, max, inT, NAME_RISE * (1f - inT), frameMs, nameAt)

        // ---- how far in ---------------------------------------------------------
        if (progressLine && track.progress != null) {
            val y = PROGRESS_Y
            rect.set(left, y - LINE / 2f, right, y + LINE / 2f)
            paint.color = NativeKit.alpha(NativeKit.WHITE, 0x33)
            canvas.drawRoundRect(rect, LINE / 2f, LINE / 2f, paint)
            rect.right = left + (right - left) * track.progress.coerceIn(0f, 1f)
            if (rect.width() >= LINE) {
                paint.color = NativeKit.alpha(NativeKit.WHITE, 0xD9)
                canvas.drawRoundRect(rect, LINE / 2f, LINE / 2f, paint)
            }
        }

        // ---- the transport ------------------------------------------------------
        // A compact group in the middle of the text column, evenly spaced, as HyperOS sets its
        // three, not flung to the panel's edges.
        val mid = (left + right) / 2f
        val centres = floatArrayOf(mid - TRANSPORT_STEP, mid, mid + TRANSPORT_STEP)
        for (i in 0..2) {
            val down = if (i == pressed) press.coerceIn(0f, 1f) else 0f
            if (down > 0f) {
                // Felt more than seen: a faint disc, just larger than the glyph.
                paint.color = NativeKit.alpha(NativeKit.WHITE, (PRESS_ALPHA * down).toInt())
                canvas.drawCircle(centres[i], TRANSPORT_CY, PRESS_DISC * (0.85f + 0.15f * down), paint)
            }
            val s = 1f - 0.1f * down
            canvas.save()
            canvas.scale(s, s, centres[i], TRANSPORT_CY)
            when (i) {
                0 -> skip(canvas, centres[i], forward = false)
                1 -> playPause(canvas, centres[i])
                else -> skip(canvas, centres[i], forward = true)
            }
            canvas.restore()
        }
        if (layer != -1) canvas.restoreToCount(layer)
        if (playT != playTarget) animating = true
        return Hits(centres, RectF(centres[0] - PRESS_R, TRANSPORT_CY - PRESS_R, centres[2] + PRESS_R, TRANSPORT_CY + PRESS_R))
    }

    // ---- the targets, eased --------------------------------------------------------

    private fun retarget(track: Track, frameMs: Long) {
        val dt = if (lastFrame == 0L) 0L else (frameMs - lastFrame).coerceIn(0L, 100L)
        lastFrame = frameMs
        playTarget = if (track.playing) 1f else 0f
        // A short exponential approach: quick, soft at the end, and interruptible by nature.
        playT += (playTarget - playT) * (dt / PLAY_TAU_MS).coerceAtMost(1f)
        if (kotlin.math.abs(playTarget - playT) < 0.004f) playT = playTarget

        if (track.artKey != artKey) {
            val first = artKey == null
            artKey = track.artKey
            artPrev = if (first) null else artNow
            artNow = track.art
            artAt = if (first) frameMs - ART_MS else frameMs
            val target = track.art?.let { colourOf(track.artKey, it) } ?: NO_ART_GLOW
            glowFrom = if (first) target else glowNow(frameMs)
            glowTo = target
            glowAt = frameMs
        } else if (track.art != null && artNow == null) {
            // The cover arrived after the name (players often send it a moment later).
            artNow = track.art
            artPrev = null
            artAt = frameMs
            glowFrom = glowNow(frameMs)
            glowTo = colourOf(track.artKey, track.art)
            glowAt = frameMs
        }
        val name = track.title + "\u0000" + track.artist
        if (name != nameNow) {
            val first = nameNow.isEmpty()
            namePrev = if (first) "" else nameNow
            nameNow = name
            nameAt = if (first) frameMs - NAME_MS else frameMs
        }
    }

    private fun glowNow(frameMs: Long): Int {
        val t = ease(frameMs - glowAt, GLOW_MS)
        if (t < 1f) animating = true
        return NativeKit.mix(glowFrom, glowTo, t)
    }

    /** A cover shrunk to a few pixels: drawn back large and filtered, it is a blur, for nothing. */
    private val blurs = HashMap<Bitmap, Bitmap>()

    private fun blurred(canvas: Canvas, art: Bitmap, w: Float, h: Float, alpha: Int) {
        if (alpha <= 0) return
        val small = blurs.getOrPut(art) {
            if (blurs.size > 4) blurs.clear()
            Bitmap.createScaledBitmap(art, BLUR_PX, BLUR_PX, true)
        }
        paint.alpha = alpha.coerceIn(0, 255)
        // Cover the panel: the picture's square stretched across the wider panel's middle.
        val side = maxOf(w, h)
        rect.set((w - side) / 2f, (h - side) / 2f, (w + side) / 2f, (h + side) / 2f)
        canvas.drawBitmap(small, null, rect, paint)
        paint.alpha = 255
    }

    /** The colour [art] glows, cached by [key]: what the panel's accent follows when it follows the music. */
    fun paletteOf(key: String, art: Bitmap): Int = colourOf(key, art)

    private fun colourOf(key: String, art: Bitmap): Int = palettes.getOrPut(key) {
        if (palettes.size > 32) palettes.clear()
        val small = Bitmap.createScaledBitmap(art, SAMPLE, SAMPLE, true)
        val px = IntArray(SAMPLE * SAMPLE)
        small.getPixels(px, 0, SAMPLE, 0, 0, SAMPLE, SAMPLE)
        if (small !== art) small.recycle()
        ArtPalette.glow(px)
    }

    /** easeOutCubic over [ms]: 0 at the start, 1 from [ms] on. */
    private fun ease(elapsed: Long, ms: Long): Float {
        val t = (elapsed.toFloat() / ms).coerceIn(0f, 1f)
        val u = 1f - t
        return 1f - u * u * u
    }

    // ---- pieces ------------------------------------------------------------------------

    private fun tile(canvas: Canvas, art: Bitmap, box: RectF, alpha: Int, scale: Float) {
        if (alpha <= 0) return
        // Centre-cropped to a square, its corners the panel's radius: a cover is square, but
        // not every player sends a square one.
        val side = minOf(art.width, art.height).toFloat()
        val k = box.width() / side
        matrix.reset()
        matrix.setScale(k, k)
        matrix.postTranslate(box.left - (art.width - side) / 2f * k, box.top - (art.height - side) / 2f * k)
        val shader = BitmapShader(art, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        shader.setLocalMatrix(matrix)
        canvas.save()
        canvas.scale(scale, scale, box.centerX(), box.centerY())
        paint.shader = shader
        paint.alpha = alpha.coerceIn(0, 255)
        canvas.drawRoundRect(box, tileRadius, tileRadius, paint)
        paint.shader = null
        paint.alpha = 255
        // A hairline, so a black cover still reads as a tile on the black panel.
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.5f
        paint.color = NativeKit.alpha(NativeKit.WHITE, (0x1F * alpha / 255f).toInt())
        canvas.drawRoundRect(box, tileRadius, tileRadius, paint)
        paint.style = Paint.Style.FILL
        canvas.restore()
    }

    /** No cover: a tile in the light's colour with a note on it, rather than an empty hole. */
    private fun noArt(canvas: Canvas, box: RectF, glow: Int, alpha: Int) {
        if (alpha <= 0) return
        paint.shader = LinearGradient(box.left, box.top, box.right, box.bottom,
            NativeKit.mix(glow, NativeKit.BLACK, 0.35f), NativeKit.mix(glow, NativeKit.BLACK, 0.75f), Shader.TileMode.CLAMP)
        paint.alpha = alpha
        canvas.drawRoundRect(box, tileRadius, tileRadius, paint)
        paint.shader = null
        paint.color = NativeKit.alpha(NativeKit.WHITE, (0xCC * alpha / 255f).toInt())
        // A quaver: a head and a stem with its flag, drawn rather than set, so no font is needed.
        val cx = box.centerX(); val cy = box.centerY(); val u = box.width() / 10f
        canvas.drawOval(cx - 2.3f * u, cy + 0.6f * u, cx + 0.3f * u, cy + 2.6f * u, paint)
        canvas.drawRect(cx - 0.3f * u, cy - 2.6f * u, cx + 0.3f * u, cy + 1.6f * u, paint)
        path.reset()
        path.moveTo(cx + 0.3f * u, cy - 2.6f * u)
        path.cubicTo(cx + 1.5f * u, cy - 1.8f * u, cx + 2.4f * u, cy - 1.4f * u, cx + 1.9f * u, cy + 0.2f * u)
        path.cubicTo(cx + 1.8f * u, cy - 1.0f * u, cx + 1.0f * u, cy - 1.3f * u, cx + 0.3f * u, cy - 1.4f * u)
        path.close()
        canvas.drawPath(path, paint)
    }

    /** The title over the artist, [t] how present, [lift] how far off its place it rides. */
    private fun name(canvas: Canvas, both: String, left: Float, max: Float, t: Float, lift: Float, frameMs: Long, since: Long) {
        if (t <= 0.01f || both.isEmpty()) return
        val title = both.substringBefore('\u0000')
        val artist = both.substringAfter('\u0000', "")
        NativeKit.weigh(text, face, 600)
        text.textSize = TITLE
        text.color = NativeKit.alpha(NativeKit.WHITE, (0xFF * t).toInt())
        if (NativeKit.marquee(canvas, title, left, TITLE_BASE + lift, max, text, frameMs - since)) animating = true
        if (artist.isNotBlank()) {
            NativeKit.weigh(text, face, 450)
            text.textSize = ARTIST
            text.color = NativeKit.alpha(NativeKit.WHITE, (0xA6 * t).toInt())
            if (NativeKit.marquee(canvas, artist, left, ARTIST_BASE + lift, max, text, frameMs - since)) animating = true
        }
    }

    private fun skip(canvas: Canvas, cx: Float, forward: Boolean) {
        // A bar and a triangle, rounded, the bar on the side it skips to.
        val h = GLYPH
        val k = if (forward) 1f else -1f
        val triW = h * 0.62f
        val barW = h * 0.13f
        val total = triW + barW + h * 0.06f
        val x0 = cx - k * total / 2f
        paint.color = NativeKit.WHITE
        path.reset()
        path.moveTo(x0, TRANSPORT_CY - h / 2f)
        path.lineTo(x0 + k * triW, TRANSPORT_CY)
        path.lineTo(x0, TRANSPORT_CY + h / 2f)
        path.close()
        val bx = x0 + k * (triW + h * 0.06f)
        rect.set(minOf(bx, bx + k * barW), TRANSPORT_CY - h / 2f, maxOf(bx, bx + k * barW), TRANSPORT_CY + h / 2f)
        canvas.drawRoundRect(rect, barW / 2f, barW / 2f, paint)
        drawRounded(canvas, path)
    }

    private fun playPause(canvas: Canvas, cx: Float) {
        // Crossfaded and turned a little, so play-to-pause reads as one glyph becoming another.
        val h = GLYPH * 1.12f
        val p = playT
        paint.color = NativeKit.alpha(NativeKit.WHITE, (255 * p).toInt())
        if (p > 0.01f) {
            canvas.save()
            canvas.scale(0.85f + 0.15f * p, 0.85f + 0.15f * p, cx, TRANSPORT_CY)
            val barW = h * 0.24f
            val gap = h * 0.22f
            rect.set(cx - gap / 2f - barW, TRANSPORT_CY - h / 2f, cx - gap / 2f, TRANSPORT_CY + h / 2f)
            canvas.drawRoundRect(rect, barW / 2.4f, barW / 2.4f, paint)
            rect.set(cx + gap / 2f, TRANSPORT_CY - h / 2f, cx + gap / 2f + barW, TRANSPORT_CY + h / 2f)
            canvas.drawRoundRect(rect, barW / 2.4f, barW / 2.4f, paint)
            canvas.restore()
        }
        if (p < 0.99f) {
            paint.color = NativeKit.alpha(NativeKit.WHITE, (255 * (1f - p)).toInt())
            canvas.save()
            val s = 0.85f + 0.15f * (1f - p)
            canvas.scale(s, s, cx, TRANSPORT_CY)
            val tw = h * 0.86f
            path.reset()
            path.moveTo(cx - tw * 0.40f, TRANSPORT_CY - h / 2f)
            path.lineTo(cx + tw * 0.60f, TRANSPORT_CY)
            path.lineTo(cx - tw * 0.40f, TRANSPORT_CY + h / 2f)
            path.close()
            drawRounded(canvas, path)
            canvas.restore()
        }
        paint.alpha = 255
    }

    private val corner = android.graphics.CornerPathEffect(5f)

    /** [p] with its corners softened the way the system's glyphs are, and the paint left as it was. */
    private fun drawRounded(canvas: Canvas, p: Path) {
        paint.pathEffect = corner
        canvas.drawPath(p, paint)
        paint.pathEffect = null
    }

    companion object {
        /** The tile's top, and its side. */
        const val TOP = 40f
        const val ART = 164f
        const val ART_RADIUS = 26f

        const val TITLE = 42f
        const val ARTIST = 31f
        const val TITLE_BASE = 288f
        const val ARTIST_BASE = 334f
        const val NAME_RISE = 10f

        const val PROGRESS_Y = 382f
        const val LINE = 4f

        const val TRANSPORT_CY = 470f
        const val GLYPH = 40f
        const val PRESS_R = 46f
        /** Between the three glyphs' centres. */
        const val TRANSPORT_STEP = 128f
        const val PRESS_DISC = 35f
        const val PRESS_ALPHA = 0x10
        /** The light with no cover: a dark slate, and lower. */
        const val NO_ART_GLOW = 0xFF3C4658.toInt()
        const val NO_ART_LIGHT = 0.7f

        const val ART_MS = 420L
        const val NAME_MS = 360L
        const val GLOW_MS = 900L
        const val PLAY_TAU_MS = 90f

        private const val SAMPLE = 24
        private const val BLUR_PX = 10
    }
}
