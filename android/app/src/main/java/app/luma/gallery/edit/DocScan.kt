package app.luma.gallery.edit

import kotlin.math.hypot
import kotlin.math.roundToInt

/** «Escanear documento»: how the page comes out. */
enum class ScanMode { COLOR, DOCUMENT, BLACK_WHITE }

/**
 * The scanner's maths, pure and tested (pixels are 0xAARRGGBB, row by row; corners are normalized 0..1 in the order
 * top-left, top-right, bottom-right, bottom-left):
 * - [corners]: the page is the biggest bright area; its corners are its extreme points along the diagonals.
 * - [homography] and [warp]: straighten the four corners into a rectangle (perspective correction).
 * - [clean]: «Documento» divides each colour by the local background (shadows go away); «B/N» keeps ink and paper.
 */
object DocScan {
    val FULL = listOf(Pt(0.04f, 0.04f), Pt(0.96f, 0.04f), Pt(0.96f, 0.96f), Pt(0.04f, 0.96f))

    /** The page in a small picture ([w]×[h], at most a few hundred pixels a side); null when nothing stands out. */
    fun corners(pixels: IntArray, w: Int, h: Int): List<Pt>? {
        if (w < 8 || h < 8) return null
        val luma = IntArray(w * h) { Pixels.luma(pixels[it]) }
        val cut = otsu(Pixels.histogram(pixels))
        val bright = BooleanArray(w * h) { luma[it] > cut }
        val seen = BooleanArray(w * h)
        var best: IntArray? = null
        val queue = IntArray(w * h)
        for (start in 0 until w * h) {
            if (!bright[start] || seen[start]) continue
            var head = 0; var tail = 0
            queue[tail++] = start; seen[start] = true
            while (head < tail) {
                val i = queue[head++]; val x = i % w; val y = i / w
                if (x > 0 && bright[i - 1] && !seen[i - 1]) { seen[i - 1] = true; queue[tail++] = i - 1 }
                if (x < w - 1 && bright[i + 1] && !seen[i + 1]) { seen[i + 1] = true; queue[tail++] = i + 1 }
                if (y > 0 && bright[i - w] && !seen[i - w]) { seen[i - w] = true; queue[tail++] = i - w }
                if (y < h - 1 && bright[i + w] && !seen[i + w]) { seen[i + w] = true; queue[tail++] = i + w }
            }
            if (tail > (best?.size ?: 0)) best = queue.copyOf(tail)
        }
        val region = best ?: return null
        // Too small (noise) or the whole picture (nothing to straighten).
        if (region.size < w * h / 10 || region.size > w * h * 97 / 100) return null
        var tl = region[0]; var tr = region[0]; var br = region[0]; var bl = region[0]
        fun s(i: Int) = i % w + i / w
        fun d(i: Int) = i % w - i / w
        region.forEach { i ->
            if (s(i) < s(tl)) tl = i; if (s(i) > s(br)) br = i
            if (d(i) > d(tr)) tr = i; if (d(i) < d(bl)) bl = i
        }
        return listOf(tl, tr, br, bl).map { Pt((it % w + .5f) / w, (it / w + .5f) / h) }
    }

    /** Otsu's threshold: the brightness that best splits the histogram in two. */
    fun otsu(histogram: IntArray): Int {
        val total = histogram.sum().toDouble()
        val sumAll = histogram.indices.sumOf { it.toDouble() * histogram[it] }
        var sumB = 0.0; var weightB = 0.0; var best = 0.0; var cut = 127
        for (t in 0..255) {
            weightB += histogram[t]; if (weightB == 0.0) continue
            val weightF = total - weightB; if (weightF == 0.0) break
            sumB += t.toDouble() * histogram[t]
            val diff = sumB / weightB - (sumAll - sumB) / weightF
            val between = weightB * weightF * diff * diff
            if (between > best) { best = between; cut = t }
        }
        return cut
    }

    /** Size of the straightened page for corners [c] in pixels: the average of opposite sides. */
    fun pageSize(c: List<Pt>): Pair<Int, Int> {
        fun len(a: Pt, b: Pt) = hypot(a.x - b.x, a.y - b.y)
        val w = (len(c[0], c[1]) + len(c[3], c[2])) / 2
        val h = (len(c[0], c[3]) + len(c[1], c[2])) / 2
        return w.roundToInt().coerceAtLeast(1) to h.roundToInt().coerceAtLeast(1)
    }

    /**
     * The 3×3 matrix (row by row, last entry 1) that takes each [from] point to the [to] point with the same index
     * (four points each), solving the 8 equations by Gaussian elimination. Null when three points are in a line.
     */
    fun homography(from: List<Pt>, to: List<Pt>): DoubleArray? {
        val a = Array(8) { DoubleArray(9) }
        for (k in 0..3) {
            val (x, y) = from[k].x.toDouble() to from[k].y.toDouble()
            val (u, v) = to[k].x.toDouble() to to[k].y.toDouble()
            a[2 * k] = doubleArrayOf(x, y, 1.0, 0.0, 0.0, 0.0, -u * x, -u * y, u)
            a[2 * k + 1] = doubleArrayOf(0.0, 0.0, 0.0, x, y, 1.0, -v * x, -v * y, v)
        }
        for (col in 0..7) {
            val pivot = (col..7).maxByOrNull { kotlin.math.abs(a[it][col]) }!!
            if (kotlin.math.abs(a[pivot][col]) < 1e-12) return null
            val tmp = a[col]; a[col] = a[pivot]; a[pivot] = tmp
            for (r in 0..7) if (r != col) {
                val f = a[r][col] / a[col][col]
                for (c in col..8) a[r][c] -= f * a[col][c]
            }
        }
        return DoubleArray(9) { if (it == 8) 1.0 else a[it][8] / a[it][it] }
    }

    fun map(m: DoubleArray, x: Double, y: Double): Pair<Double, Double> {
        val z = m[6] * x + m[7] * y + m[8]
        return (m[0] * x + m[1] * y + m[2]) / z to (m[3] * x + m[4] * y + m[5]) / z
    }

    /** The quadrilateral [corners] (pixels of the [w]×[h] source) straightened into an [outW]×[outH] page. */
    fun warp(pixels: IntArray, w: Int, h: Int, corners: List<Pt>, outW: Int, outH: Int): IntArray? {
        val rect = listOf(Pt(0f, 0f), Pt(outW - 1f, 0f), Pt(outW - 1f, outH - 1f), Pt(0f, outH - 1f))
        val m = homography(rect, corners) ?: return null
        val out = IntArray(outW * outH)
        for (y in 0 until outH) for (x in 0 until outW) {
            val (sx, sy) = map(m, x.toDouble(), y.toDouble())
            out[y * outW + x] = sample(pixels, w, h, sx, sy)
        }
        return out
    }

    /** Bilinear sample at ([x], [y]), clamped to the picture. */
    fun sample(p: IntArray, w: Int, h: Int, x: Double, y: Double): Int {
        val cx = x.coerceIn(0.0, w - 1.0); val cy = y.coerceIn(0.0, h - 1.0)
        val x0 = cx.toInt(); val y0 = cy.toInt(); val x1 = minOf(x0 + 1, w - 1); val y1 = minOf(y0 + 1, h - 1)
        val fx = cx - x0; val fy = cy - y0
        fun ch(c: Int, s: Int) = (c shr s) and 255
        var out = 0xFF shl 24
        for (s in intArrayOf(16, 8, 0)) {
            val top = ch(p[y0 * w + x0], s) * (1 - fx) + ch(p[y0 * w + x1], s) * fx
            val bottom = ch(p[y1 * w + x0], s) * (1 - fx) + ch(p[y1 * w + x1], s) * fx
            out = out or ((top * (1 - fy) + bottom * fy).roundToInt().coerceIn(0, 255) shl s)
        }
        return out
    }

    /** «Color» leaves the page as it is; «Documento» removes shadows and whitens the paper; «B/N» is ink on white. */
    fun clean(pixels: IntArray, w: Int, h: Int, mode: ScanMode): IntArray {
        if (mode == ScanMode.COLOR) return pixels.copyOf()
        val radius = (maxOf(w, h) / 24).coerceAtLeast(2)
        val out = IntArray(pixels.size)
        if (mode == ScanMode.BLACK_WHITE) {
            val luma = IntArray(pixels.size) { Pixels.luma(pixels[it]) }
            val mean = boxMean(luma, w, h, radius)
            for (i in pixels.indices) out[i] = if (luma[i] < mean[i] * 0.86) 0xFF000000.toInt() else -1
            return out
        }
        val channels = intArrayOf(16, 8, 0).map { s -> IntArray(pixels.size) { (pixels[it] shr s) and 255 } }
        val backgrounds = channels.map { boxMean(it, w, h, radius) }
        for (i in pixels.indices) {
            var c = 0xFF shl 24
            for ((k, s) in intArrayOf(16, 8, 0).withIndex()) {
                val bg = backgrounds[k][i].coerceAtLeast(1.0)
                // Paper (as bright as its surroundings) becomes white; ink keeps its contrast, a little stronger.
                val v = (channels[k][i] / bg * 255.0).let { 255.0 - (255.0 - it) * 1.25 }
                c = c or (v.roundToInt().coerceIn(0, 255) shl s)
            }
            out[i] = c
        }
        return out
    }

    /** The mean of each pixel's (2r+1)² neighbourhood, with a summed-area table. */
    fun boxMean(v: IntArray, w: Int, h: Int, r: Int): DoubleArray {
        val sat = LongArray((w + 1) * (h + 1))
        for (y in 0 until h) { var row = 0L; for (x in 0 until w) { row += v[y * w + x]; sat[(y + 1) * (w + 1) + x + 1] = sat[y * (w + 1) + x + 1] + row } }
        return DoubleArray(w * h) { i ->
            val x = i % w; val y = i / w
            val x0 = maxOf(0, x - r); val y0 = maxOf(0, y - r); val x1 = minOf(w, x + r + 1); val y1 = minOf(h, y + r + 1)
            val sum = sat[y1 * (w + 1) + x1] - sat[y0 * (w + 1) + x1] - sat[y1 * (w + 1) + x0] + sat[y0 * (w + 1) + x0]
            sum.toDouble() / ((x1 - x0) * (y1 - y0))
        }
    }
}
