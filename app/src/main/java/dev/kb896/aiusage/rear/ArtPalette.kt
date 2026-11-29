package dev.kb896.aiusage.rear

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * The colour a cover is, for the light behind the music player.
 *
 * NOT THE AVERAGE. The average of most covers is a muddy brown-grey, because a cover is a
 * picture of something on a background and the two average to neither. What the eye calls
 * "the cover's colour" is its most present VIVID hue: the green of a green sleeve even
 * when half of it is black. So pixels are binned by hue, each weighted by how saturated
 * and how bright it is, and the heaviest bin wins — its pixels averaged for the colour
 * itself, so it is a colour that is actually on the cover.
 *
 * A cover with no vivid hue at all (black and white, a grey photograph) gets [NEUTRAL]
 * rather than whichever grey happened to win: a coloured glow behind a monochrome cover
 * looks like a mistake, a soft cool white looks intentional.
 *
 * Pure: pixels in, colours out, so it is tested on the JVM. The bitmap is shrunk to a few
 * hundred pixels before it gets here (NativeMediaPainter), which is all a hue needs.
 */
object ArtPalette {

    /** The glow for a cover with no colour to speak of: a cool, quiet white. */
    const val NEUTRAL = 0xFF5E6878.toInt()

    private const val BINS = 24
    /** Below this saturation a pixel is grey, and votes for no hue. */
    private const val MIN_SAT = 0.18f
    /** Below this brightness a pixel is black, whatever its hue says. */
    private const val MIN_VAL = 0.14f
    /** The winning hue needs at least this share of the cover's weight to count as its colour. */
    private const val MIN_SHARE = 0.025f

    /**
     * The cover's colour, as it should glow: its hue, saturated enough to read as a colour
     * on black and bright enough to light the panel, but never neon.
     */
    fun glow(pixels: IntArray): Int {
        val dominant = dominant(pixels) ?: return NEUTRAL
        val hsv = hsv(dominant)
        // Lifted into a band that glows well on an OLED: a near-black navy cover still
        // gives a navy light, not no light; a highlighter-yellow one is calmed.
        val s = hsv[1].coerceIn(0.45f, 0.85f)
        val v = hsv[2].coerceIn(0.55f, 0.82f)
        return fromHsv(hsv[0], s, v)
    }

    /** The most present vivid colour on the cover, or null if it has none. */
    fun dominant(pixels: IntArray): Int? {
        val weight = FloatArray(BINS)
        val r = FloatArray(BINS); val g = FloatArray(BINS); val b = FloatArray(BINS)
        var total = 0f
        val hsv = FloatArray(3)
        for (p in pixels) {
            if ((p ushr 24) < 0x80) continue
            hsvInto(p, hsv)
            val w0 = hsv[2]
            total += w0
            if (hsv[1] < MIN_SAT || hsv[2] < MIN_VAL) continue
            // Saturation counts double: a vivid patch is more "the colour" than a pale one
            // of the same area.
            val w = hsv[1] * hsv[1] * hsv[2]
            val bin = ((hsv[0] / 360f) * BINS).toInt().coerceIn(0, BINS - 1)
            weight[bin] += w
            r[bin] += ((p shr 16) and 0xFF) * w
            g[bin] += ((p shr 8) and 0xFF) * w
            b[bin] += (p and 0xFF) * w
        }
        // A hue near a bin's edge is split between two bins; the winner is judged with its
        // neighbours so a cover's one colour is not halved by where 15° happens to fall.
        var best = -1
        var bestW = 0f
        for (i in 0 until BINS) {
            val w = weight[i] + 0.5f * (weight[(i + 1) % BINS] + weight[(i + BINS - 1) % BINS])
            if (w > bestW) { bestW = w; best = i }
        }
        if (best < 0 || total <= 0f || weight[best] / total < MIN_SHARE) return null
        val w = weight[best]
        return (0xFF shl 24) or ((r[best] / w).toInt().coerceIn(0, 255) shl 16) or
            ((g[best] / w).toInt().coerceIn(0, 255) shl 8) or (b[best] / w).toInt().coerceIn(0, 255)
    }

    fun hsv(c: Int): FloatArray = FloatArray(3).also { hsvInto(c, it) }

    private fun hsvInto(c: Int, out: FloatArray) {
        val r = ((c shr 16) and 0xFF) / 255f
        val g = ((c shr 8) and 0xFF) / 255f
        val b = (c and 0xFF) / 255f
        val mx = max(r, max(g, b))
        val mn = min(r, min(g, b))
        val d = mx - mn
        val h = when {
            d == 0f -> 0f
            mx == r -> 60f * (((g - b) / d) % 6f)
            mx == g -> 60f * ((b - r) / d + 2f)
            else -> 60f * ((r - g) / d + 4f)
        }
        out[0] = if (h < 0f) h + 360f else h
        out[1] = if (mx == 0f) 0f else d / mx
        out[2] = mx
    }

    fun fromHsv(h: Float, s: Float, v: Float): Int {
        val c = v * s
        val x = c * (1f - abs((h / 60f) % 2f - 1f))
        val m = v - c
        val (r, g, b) = when ((h / 60f).toInt().coerceIn(0, 5)) {
            0 -> Triple(c, x, 0f)
            1 -> Triple(x, c, 0f)
            2 -> Triple(0f, c, x)
            3 -> Triple(0f, x, c)
            4 -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        fun ch(f: Float) = ((f + m) * 255f).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (ch(r) shl 16) or (ch(g) shl 8) or ch(b)
    }
}
