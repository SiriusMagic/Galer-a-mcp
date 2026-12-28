package app.luma.gallery.edit

import app.luma.gallery.data.Motor

/**
 * Blurs on raw buffers: a box blur done three times is close to a Gaussian and costs the same whatever the radius.
 * Pixels are 0xAARRGGBB row by row; planes are one float per pixel. The Rust engine blurs the pixels
 * (`motor/src/ampliar.rs`).
 */
object Blur {
    /** [pixels] blurred with radius [r] (three box passes); alpha is kept. */
    fun argb(pixels: IntArray, w: Int, h: Int, r: Int): IntArray {
        if (r <= 0 || w < 2 || h < 2) return pixels.copyOf()
        return checkNotNull(Motor.blur(pixels, w, h, r)) { "The engine could not blur ${w}x$h." }
    }

    /** One float plane blurred with radius [r] (three box passes). */
    fun plane(src: FloatArray, w: Int, h: Int, r: Int): FloatArray {
        if (r <= 0 || w < 2 || h < 2) return src.copyOf()
        val a = src.copyOf(); val b = FloatArray(src.size)
        repeat(3) { boxPlane(a, b, w, h, r, true); boxPlane(b, a, w, h, r, false) }
        return a
    }

    private fun boxPlane(src: FloatArray, dst: FloatArray, w: Int, h: Int, r: Int, horizontal: Boolean) {
        val lines = if (horizontal) h else w
        val len = if (horizontal) w else h
        val step = if (horizontal) 1 else w
        val n = (2 * r + 1).toFloat()
        for (line in 0 until lines) {
            val start = if (horizontal) line * w else line
            var s = 0f
            for (k in -r..r) s += src[start + k.coerceIn(0, len - 1) * step]
            for (i in 0 until len) {
                dst[start + i * step] = s / n
                s += src[start + (i + r + 1).coerceIn(0, len - 1) * step] - src[start + (i - r).coerceIn(0, len - 1) * step]
            }
        }
    }
}
