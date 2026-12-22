package app.luma.gallery.edit

/**
 * What a photo looks like, in numbers: its light, how much is clipped, its colour cast, what «Auto» would change and
 * the faces found. Lets Arka choose edits without ever getting the picture. Pure, tested.
 */
data class PhotoLook(val width: Int, val height: Int, val meanLuma: Int, val darkClip: Float, val brightClip: Float,
    val contrast: Int, val cast: Triple<Float, Float, Float>, val auto: FloatArray, val faces: List<Face>, val hints: List<String>)

object Looks {
    fun analyze(pixels: IntArray, w: Int, h: Int, faces: List<Face> = emptyList()): PhotoLook {
        val step = maxOf(1, pixels.size / 250_000)
        val luma = Pixels.histogram(pixels, step)
        val (r, g, b) = Pixels.channelHistograms(pixels, step)
        val total = luma.sum().coerceAtLeast(1)
        fun pct(hist: IntArray, p: Double): Int { var s = 0L; for (i in 0..255) { s += hist[i]; if (s >= total * p) return i }; return 255 }
        fun mean(hist: IntArray) = (0..255).sumOf { it.toLong() * hist[it] }.toFloat() / total
        val meanL = mean(luma)
        val dark = (0..4).sumOf { luma[it] }.toFloat() / total
        val bright = (251..255).sumOf { luma[it] }.toFloat() / total
        val spread = pct(luma, 0.95) - pct(luma, 0.05)
        val means = floatArrayOf(mean(r), mean(g), mean(b)); val grey = means.average().toFloat().coerceAtLeast(1f)
        val cast = Triple(means[0] / grey - 1f, means[1] / grey - 1f, means[2] / grey - 1f)
        val hints = buildList {
            if (meanL < 70) add("dark")
            if (meanL > 190) add("bright")
            if (spread < 90) add("low_contrast")
            if (dark > 0.08f) add("crushed_shadows")
            if (bright > 0.08f) add("blown_highlights")
            if (maxOf(kotlin.math.abs(cast.first), kotlin.math.abs(cast.second), kotlin.math.abs(cast.third)) > 0.12f) add("color_cast")
            if (faces.isNotEmpty()) add("portrait")
        }
        return PhotoLook(w, h, meanL.toInt(), dark, bright, spread, cast, ColorMath.autoLevels(r, g, b), faces, hints)
    }
}
