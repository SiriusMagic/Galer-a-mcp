package app.luma.gallery.edit

import kotlin.math.abs
import kotlin.math.exp

/** One suggested crop (fractions of the photo) and how well it follows the rule of thirds (higher is better). */
data class CropIdea(val box: Box, val score: Float)

/**
 * «Encuadre sugerido» without AI: where the photo has the most detail (edges) is taken as what matters, and the crops
 * that keep most of it on a rule-of-thirds point come first. Works on a small grey copy. Pure, tested.
 */
object Composition {
    /** Side of the small copy the suggestions are worked out on. */
    const val GRID = 48
    private val SCALES = floatArrayOf(0.6f, 0.7f, 0.8f, 0.9f)
    private const val STEPS = 12

    /** How much detail each pixel of a grey picture ([lum], 0..255) has: the size of its change to the neighbours. */
    fun energy(lum: IntArray, w: Int, h: Int): FloatArray = FloatArray(w * h) { i ->
        val x = i % w; val y = i / w
        val dx = lum[y * w + minOf(x + 1, w - 1)] - lum[y * w + maxOf(x - 1, 0)]
        val dy = lum[minOf(y + 1, h - 1) * w + x] - lum[maxOf(y - 1, 0) * w + x]
        (abs(dx) + abs(dy)).toFloat()
    }

    /** Grey levels of ARGB pixels. */
    fun luminance(px: IntArray): IntArray = IntArray(px.size) { val c = px[it]; ((c shr 16 and 255) * 299 + (c shr 8 and 255) * 587 + (c and 255) * 114) / 1000 }

    /**
     * Up to [count] crops of shape [aspect] (width / height in pixels; null: the photo's own) over an [energy] map of
     * [w]×[h], best first, each clearly different from the ones before it.
     */
    fun suggest(energy: FloatArray, w: Int, h: Int, aspect: Float? = null, count: Int = 3): List<CropIdea> {
        val total = energy.sum().takeIf { it > 0f } ?: return listOf(CropIdea(Box.FULL, 0f))
        val photo = w.toFloat() / h; val a = aspect ?: photo
        val ideas = mutableListOf<CropIdea>()
        for (s in SCALES) {
            // Size as fractions of the photo's width and height.
            val (fw, fh) = if (a >= photo) s to s * photo / a else s * a / photo to s
            if (fw > 1f || fh > 1f) continue
            for (i in 0..STEPS) for (j in 0..STEPS) {
                val left = (1f - fw) * i / STEPS; val top = (1f - fh) * j / STEPS
                ideas += CropIdea(Box(left, top, left + fw, top + fh), score(energy, w, h, total, left, top, fw, fh))
            }
        }
        val picked = mutableListOf<CropIdea>()
        for (idea in ideas.sortedByDescending { it.score }) {
            if (picked.none { overlap(it.box, idea.box) > 0.75f }) picked += idea
            if (picked.size == count) break
        }
        return picked
    }

    /** Half for how much detail stays in, half for how close that detail sits to the four thirds points of the crop. */
    private fun score(e: FloatArray, w: Int, h: Int, total: Float, left: Float, top: Float, fw: Float, fh: Float): Float {
        var inside = 0f; var thirds = 0f
        val x0 = (left * w).toInt(); val x1 = ((left + fw) * w).toInt().coerceAtMost(w)
        val y0 = (top * h).toInt(); val y1 = ((top + fh) * h).toInt().coerceAtMost(h)
        for (y in y0 until y1) for (x in x0 until x1) {
            val v = e[y * w + x]; if (v == 0f) continue
            inside += v
            val u = ((x + 0.5f) / w - left) / fw; val t = ((y + 0.5f) / h - top) / fh
            val du = minOf(abs(u - 1f / 3), abs(u - 2f / 3)); val dt = minOf(abs(t - 1f / 3), abs(t - 2f / 3))
            thirds += v * exp(-(du * du + dt * dt) / (2 * 0.08f * 0.08f))
        }
        if (inside == 0f) return 0f
        return 0.5f * inside / total + 0.5f * thirds / inside
    }

    /** Shared area over the smaller box. */
    fun overlap(a: Box, b: Box): Float {
        val w = minOf(a.right, b.right) - maxOf(a.left, b.left); val h = minOf(a.bottom, b.bottom) - maxOf(a.top, b.top)
        if (w <= 0f || h <= 0f) return 0f
        return w * h / minOf(a.width * a.height, b.width * b.height)
    }
}
