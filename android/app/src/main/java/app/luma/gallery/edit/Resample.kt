package app.luma.gallery.edit

/**
 * «HD ×2» without AI: bicubic resampling (Keys' kernel, a = -0.5, the usual «Catmull–Rom» one) done in two passes,
 * then an unsharp mask of radius 1 to bring back the edges. It does not invent detail. Pure, tested.
 */
object Resample {
    /** [pixels] ([w]×[h]) at [nw]×[nh], sharpened by [amount]. */
    fun upscale(pixels: IntArray, w: Int, h: Int, nw: Int, nh: Int, amount: Float = 0.6f): IntArray {
        val out = bicubic(pixels, w, h, nw, nh)
        if (amount <= 0f) return out
        val soft = Blur.argb(out, nw, nh, 1)
        for (i in out.indices) {
            val c = out[i]; val s = soft[i]
            fun one(shift: Int): Int { val v = (c shr shift) and 255; return (v + amount * (v - ((s shr shift) and 255)) + 0.5f).toInt().coerceIn(0, 255) }
            out[i] = (c and -0x1000000) or (one(16) shl 16) or (one(8) shl 8) or one(0)
        }
        return out
    }

    /** Bicubic resize of [pixels] from [w]×[h] to [nw]×[nh] (alpha too). */
    fun bicubic(pixels: IntArray, w: Int, h: Int, nw: Int, nh: Int): IntArray {
        val mid = pass(pixels, w, h, nw, horizontal = true)       // nw × h
        return pass(mid, nw, h, nh, horizontal = false)            // nw × nh
    }

    /** Keys' cubic weight at distance [x]. */
    fun kernel(x: Float): Float {
        val a = -0.5f; val t = kotlin.math.abs(x)
        return when {
            t <= 1f -> (a + 2f) * t * t * t - (a + 3f) * t * t + 1f
            t < 2f -> a * t * t * t - 5f * a * t * t + 8f * a * t - 4f * a
            else -> 0f
        }
    }

    private fun pass(src: IntArray, w: Int, h: Int, n: Int, horizontal: Boolean): IntArray {
        val len = if (horizontal) w else h
        val lines = if (horizontal) h else w
        val ow = if (horizontal) n else w
        val out = IntArray(if (horizontal) n * h else w * n)
        val scale = len.toFloat() / n
        val first = IntArray(n); val weights = Array(n) { FloatArray(4) }
        for (i in 0 until n) {
            val x = (i + 0.5f) * scale - 0.5f
            val x0 = kotlin.math.floor(x).toInt()
            first[i] = x0 - 1
            var sum = 0f
            for (k in 0..3) { val wgt = kernel(x - (x0 - 1 + k)); weights[i][k] = wgt; sum += wgt }
            for (k in 0..3) weights[i][k] /= sum
        }
        for (line in 0 until lines) for (i in 0 until n) {
            var a = 0f; var r = 0f; var g = 0f; var b = 0f
            for (k in 0..3) {
                val p = (first[i] + k).coerceIn(0, len - 1)
                val c = if (horizontal) src[line * w + p] else src[p * w + line]
                val wgt = weights[i][k]
                a += wgt * (c ushr 24); r += wgt * ((c shr 16) and 255); g += wgt * ((c shr 8) and 255); b += wgt * (c and 255)
            }
            fun ch(v: Float) = (v + 0.5f).toInt().coerceIn(0, 255)
            val o = if (horizontal) line * ow + i else i * ow + line
            out[o] = (ch(a) shl 24) or (ch(r) shl 16) or (ch(g) shl 8) or ch(b)
        }
        return out
    }
}
