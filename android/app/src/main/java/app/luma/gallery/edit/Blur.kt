package app.luma.gallery.edit

/**
 * Blurs on raw buffers: a box blur done three times is close to a Gaussian and costs the same whatever the radius.
 * Pixels are 0xAARRGGBB row by row; planes are one float per pixel. Pure, with tests.
 */
object Blur {
    /** [pixels] blurred with radius [r] (three box passes); alpha is kept. */
    fun argb(pixels: IntArray, w: Int, h: Int, r: Int): IntArray {
        if (r <= 0 || w < 2 || h < 2) return pixels.copyOf()
        var a = pixels.copyOf(); var b = IntArray(pixels.size)
        repeat(3) { boxArgb(a, b, w, h, r, horizontal = true); boxArgb(b, a, w, h, r, horizontal = false) }
        for (i in a.indices) a[i] = (pixels[i] and -0x1000000) or (a[i] and 0xFFFFFF)
        return a
    }

    /** One float plane blurred with radius [r] (three box passes). */
    fun plane(src: FloatArray, w: Int, h: Int, r: Int): FloatArray {
        if (r <= 0 || w < 2 || h < 2) return src.copyOf()
        val a = src.copyOf(); val b = FloatArray(src.size)
        repeat(3) { boxPlane(a, b, w, h, r, true); boxPlane(b, a, w, h, r, false) }
        return a
    }

    private fun boxArgb(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int, horizontal: Boolean) {
        val lines = if (horizontal) h else w
        val len = if (horizontal) w else h
        val step = if (horizontal) 1 else w
        val n = 2 * r + 1
        for (line in 0 until lines) {
            val start = if (horizontal) line * w else line
            var sr = 0; var sg = 0; var sb = 0
            // The edge pixel repeats outside the picture.
            for (k in -r..r) {
                val c = src[start + k.coerceIn(0, len - 1) * step]
                sr += (c shr 16) and 255; sg += (c shr 8) and 255; sb += c and 255
            }
            for (i in 0 until len) {
                dst[start + i * step] = (0xFF shl 24) or ((sr / n) shl 16) or ((sg / n) shl 8) or (sb / n)
                val out = src[start + (i - r).coerceIn(0, len - 1) * step]
                val inn = src[start + (i + r + 1).coerceIn(0, len - 1) * step]
                sr += ((inn shr 16) and 255) - ((out shr 16) and 255)
                sg += ((inn shr 8) and 255) - ((out shr 8) and 255)
                sb += (inn and 255) - (out and 255)
            }
        }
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
