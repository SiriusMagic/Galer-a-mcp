package app.luma.gallery.edit

import kotlin.math.pow
import kotlin.math.sqrt

/** A face found by Android's own detector ([android.media.FaceDetector]): its middle and the distance between the eyes, in pixels. */
data class Face(val x: Float, val y: Float, val eyes: Float)

/**
 * «Desenfoque de retrato» without a model: the subject is a mask (an oval around each face and its shoulders, or one
 * around the focus point, plus what the person paints), its edge is softened, and the rest is blurred more the
 * lower the f-number and the further from the subject. Pure, on raw buffers, tested.
 */
object Bokeh {
    /** The aperture ruler, as on a camera: lower = more blur. */
    val F_STOPS = listOf(1.0f, 1.4f, 2.0f, 2.8f, 4.0f, 5.6f, 8.0f, 11f, 16f)
    const val START_F = 2.8f

    /** The blur radius in pixels for [f] on a picture whose shorter side is [short]: ~5 % of it at f/1, little at f/16. */
    fun radius(f: Float, short: Int): Int = (short * 0.05f / f.coerceIn(1f, 16f).pow(0.85f)).toInt().coerceAtLeast(1)

    /** The subject as 0..1 per pixel: an oval for each head and a wider one for the shoulders below it. */
    fun subjectFromFaces(faces: List<Face>, w: Int, h: Int): FloatArray {
        val mask = FloatArray(w * h)
        faces.forEach { f ->
            val e = f.eyes.coerceAtLeast(4f)
            oval(mask, w, h, f.x, f.y - e * 0.2f, e * 1.35f, e * 1.85f)
            oval(mask, w, h, f.x, f.y + e * 3.6f, e * 3.2f, e * 2.6f)
            oval(mask, w, h, f.x, f.y + e * 1.6f, e * 0.9f, e * 1.2f)   // the neck
        }
        return mask
    }

    /** The subject around a focus point ([x], [y] normalized) when there is no face: an upright oval a third of the picture tall. */
    fun subjectAt(x: Float, y: Float, w: Int, h: Int): FloatArray {
        val mask = FloatArray(w * h)
        val short = minOf(w, h).toFloat()
        oval(mask, w, h, x * w, y * h, short * 0.2f, short * 0.32f)
        return mask
    }

    /** Fills the oval of centre ([cx], [cy]) and half sizes [rx], [ry] with 1. */
    fun oval(mask: FloatArray, w: Int, h: Int, cx: Float, cy: Float, rx: Float, ry: Float) {
        for (y in (cy - ry).toInt().coerceAtLeast(0)..(cy + ry).toInt().coerceAtMost(h - 1)) {
            val dy = (y + 0.5f - cy) / ry
            if (dy * dy > 1f) continue
            val half = rx * sqrt(1f - dy * dy)
            for (x in (cx - half).toInt().coerceAtLeast(0)..(cx + half).toInt().coerceAtMost(w - 1)) mask[y * w + x] = 1f
        }
    }

    /** The mask's edge softened over about [r] pixels. */
    fun feather(mask: FloatArray, w: Int, h: Int, r: Int): FloatArray = Blur.plane(mask, w, h, r / 2).also { m -> for (i in m.indices) m[i] = m[i].coerceIn(0f, 1f) }

    /**
     * How far each pixel is from the subject (mask ≥ 0.5), 0..1 where 1 is a quarter of the shorter side or more
     * (a two-pass chamfer distance).
     */
    fun distance(mask: FloatArray, w: Int, h: Int): FloatArray {
        val big = 1e9f
        val d = FloatArray(w * h) { if (mask[it] >= 0.5f) 0f else big }
        val diag = 1.4142f
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x; var v = d[i]
            if (x > 0) v = minOf(v, d[i - 1] + 1f)
            if (y > 0) { v = minOf(v, d[i - w] + 1f); if (x > 0) v = minOf(v, d[i - w - 1] + diag); if (x < w - 1) v = minOf(v, d[i - w + 1] + diag) }
            d[i] = v
        }
        for (y in h - 1 downTo 0) for (x in w - 1 downTo 0) {
            val i = y * w + x; var v = d[i]
            if (x < w - 1) v = minOf(v, d[i + 1] + 1f)
            if (y < h - 1) { v = minOf(v, d[i + w] + 1f); if (x < w - 1) v = minOf(v, d[i + w + 1] + diag); if (x > 0) v = minOf(v, d[i + w - 1] + diag) }
            d[i] = v
        }
        val reach = minOf(w, h) * 0.25f
        for (i in d.indices) d[i] = if (d[i] >= big) 1f else (d[i] / reach).coerceIn(0f, 1f)
        return d
    }

    /**
     * The photo with the background blurred: [subject] (0..1, already feathered) stays sharp; the rest is blurred with
     * a radius from [f], half of it right next to the subject growing to all of it further away. The background is
     * blurred without the subject's own colours (a weighted blur on a smaller copy), so no halo leaks out of it.
     */
    fun render(pixels: IntArray, w: Int, h: Int, subject: FloatArray, f: Float): IntArray {
        val r = radius(f, minOf(w, h))
        val k = maxOf(1, minOf(w, h) / 480)          // the blur is worked on a copy k times smaller
        val sw = (w + k - 1) / k; val sh = (h + k - 1) / k
        val red = FloatArray(sw * sh); val green = FloatArray(sw * sh); val blue = FloatArray(sw * sh); val weight = FloatArray(sw * sh)
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x; val j = (y / k) * sw + x / k
            val bg = 1f - subject[i]
            val c = pixels[i]
            red[j] += bg * ((c shr 16) and 255); green[j] += bg * ((c shr 8) and 255); blue[j] += bg * (c and 255); weight[j] += bg
        }
        val small = (r / k).coerceAtLeast(1)
        fun blurred(radius: Int) = listOf(red, green, blue, weight).map { Blur.plane(it, sw, sh, radius) }
        val near = blurred((small / 2).coerceAtLeast(1)); val far = blurred(small)
        val dist = distance(subject, w, h)
        val out = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            val fx = (x + 0.5f) / k - 0.5f; val fy = (y + 0.5f) / k - 0.5f
            val t = dist[i]
            val c = pixels[i]
            val keep = subject[i]
            val wn = sample(near[3], sw, sh, fx, fy); val wf = sample(far[3], sw, sh, fx, fy)
            fun one(ch: Int, shift: Int): Int {
                val own = ((c shr shift) and 255).toFloat()
                val bg = if (wf > 1e-3f && wn > 1e-3f) {
                    val a = sample(near[ch], sw, sh, fx, fy) / wn; val b = sample(far[ch], sw, sh, fx, fy) / wf
                    a + (b - a) * t
                } else own
                return (bg + (own - bg) * keep + 0.5f).toInt().coerceIn(0, 255)
            }
            out[i] = (c and -0x1000000) or (one(0, 16) shl 16) or (one(1, 8) shl 8) or one(2, 0)
        }
        return out
    }

    private fun sample(p: FloatArray, w: Int, h: Int, fx: Float, fy: Float): Float {
        val x = fx.coerceIn(0f, (w - 1).toFloat()); val y = fy.coerceIn(0f, (h - 1).toFloat())
        val x0 = x.toInt(); val y0 = y.toInt(); val x1 = (x0 + 1).coerceAtMost(w - 1); val y1 = (y0 + 1).coerceAtMost(h - 1)
        val ax = x - x0; val ay = y - y0
        return (p[y0 * w + x0] * (1 - ax) + p[y0 * w + x1] * ax) * (1 - ay) + (p[y1 * w + x0] * (1 - ax) + p[y1 * w + x1] * ax) * ay
    }
}
