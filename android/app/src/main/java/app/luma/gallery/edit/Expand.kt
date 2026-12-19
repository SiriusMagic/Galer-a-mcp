package app.luma.gallery.edit

import kotlin.math.ceil
import kotlin.math.roundToInt

/** How many pixels «Ampliar» adds on each side. */
data class Margins(val left: Int, val top: Int, val right: Int, val bottom: Int)

/**
 * «Ampliar» without AI: the canvas grows to a shape (width / height) or, with none, by 10 % on each side, and the new
 * borders repeat the photo as in a mirror. Nothing is invented. Pure, tested.
 */
object Expand {
    const val MORE = 0.1f

    /**
     * The margins that make a [w]×[h] photo [ratio] wide (null: [MORE] on each side). The photo stays whole and
     * centred; a mirror can add at most the photo's own size on a side, so very different shapes stop there.
     */
    fun margins(w: Int, h: Int, ratio: Float?): Margins {
        val (tw, th) = when {
            ratio == null -> (w + 2 * (w * MORE).roundToInt()) to (h + 2 * (h * MORE).roundToInt())
            w.toFloat() / h >= ratio -> w to ceil(w / ratio).toInt()
            else -> ceil(h * ratio).toInt() to h
        }
        val dx = (tw - w).coerceIn(0, 2 * (w - 1)); val dy = (th - h).coerceIn(0, 2 * (h - 1))
        return Margins(dx / 2, dy / 2, dx - dx / 2, dy - dy / 2)
    }

    /** Index [i] folded back into 0 until [n], as a mirror at each edge does. */
    fun reflect(i: Int, n: Int): Int = when {
        i < 0 -> (-i - 1).coerceAtMost(n - 1)
        i >= n -> (2 * n - 1 - i).coerceAtLeast(0)
        else -> i
    }

    /** [px] (ARGB, [w]×[h]) on the bigger canvas of [m], its borders mirrored. */
    fun mirror(px: IntArray, w: Int, h: Int, m: Margins): IntArray {
        val nw = w + m.left + m.right; val nh = h + m.top + m.bottom
        val out = IntArray(nw * nh)
        for (y in 0 until nh) {
            val row = reflect(y - m.top, h) * w
            for (x in 0 until nw) out[y * nw + x] = px[row + reflect(x - m.left, w)]
        }
        return out
    }
}
