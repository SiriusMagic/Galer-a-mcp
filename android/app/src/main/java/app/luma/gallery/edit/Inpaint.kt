package app.luma.gallery.edit

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * «Quitar objetos» without AI: the painted area is rebuilt with the fast marching method of A. Telea (2004). The hole
 * is filled from its edge inwards, in order of distance to the edge; each new pixel is a weighted average of the known
 * pixels around it, favouring those close by, on the same «level» and in the direction the edge moves. Good for
 * wires, spots, small people on plain or soft backgrounds; it does not invent texture. Pure, tested.
 */
object Inpaint {
    private const val KNOWN: Byte = 0
    private const val BAND: Byte = 1
    private const val INSIDE: Byte = 2

    /**
     * [pixels] with every pixel where [mask] is true rebuilt. Only the part around the mask is worked on; when that
     * part is bigger than [maxSide] it is worked on a smaller copy and the filled pixels are scaled back up.
     */
    fun fill(pixels: IntArray, w: Int, h: Int, mask: BooleanArray, radius: Int = 5, maxSide: Int = 900): IntArray {
        val out = pixels.copyOf()
        var x0 = w; var y0 = h; var x1 = -1; var y1 = -1
        for (i in mask.indices) if (mask[i]) { val x = i % w; val y = i / w; if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; if (y > y1) y1 = y }
        if (x1 < 0 || (x1 - x0 + 1) * (y1 - y0 + 1) == w * h && mask.all { it }) return out
        // The work area: the mask's box and a margin to take colours from.
        val margin = maxOf(radius * 3, (maxOf(x1 - x0, y1 - y0) * 0.25f).toInt())
        val ax = (x0 - margin).coerceAtLeast(0); val ay = (y0 - margin).coerceAtLeast(0)
        val aw = (x1 + margin).coerceAtMost(w - 1) - ax + 1; val ah = (y1 + margin).coerceAtMost(h - 1) - ay + 1
        val k = maxOf(1, (maxOf(aw, ah) + maxSide - 1) / maxSide)   // shrink factor (1 = full size)
        val sw = (aw + k - 1) / k; val sh = (ah + k - 1) / k
        val small = IntArray(sw * sh); val smallMask = BooleanArray(sw * sh)
        for (sy in 0 until sh) for (sx in 0 until sw) {
            var r = 0; var g = 0; var b = 0; var n = 0; var m = false
            for (dy in 0 until k) for (dx in 0 until k) {
                val x = ax + sx * k + dx; val y = ay + sy * k + dy
                if (x >= ax + aw || y >= ay + ah) continue
                val i = y * w + x
                if (mask[i]) m = true
                else { val c = pixels[i]; r += (c shr 16) and 255; g += (c shr 8) and 255; b += c and 255; n++ }
            }
            smallMask[sy * sw + sx] = m
            small[sy * sw + sx] = if (n == 0) 0 else (0xFF shl 24) or ((r / n) shl 16) or ((g / n) shl 8) or (b / n)
        }
        val filled = telea(small, sw, sh, smallMask, maxOf(2, radius / k + 1))
        for (y in ay until ay + ah) for (x in ax until ax + aw) {
            val i = y * w + x
            if (!mask[i]) continue
            val c = if (k == 1) filled[(y - ay) * sw + (x - ax)] else bilinear(filled, sw, sh, (x - ax + 0.5f) / k - 0.5f, (y - ay + 0.5f) / k - 0.5f)
            out[i] = (pixels[i] and -0x1000000) or (c and 0xFFFFFF)
        }
        return out
    }

    /** Telea's fast marching on the whole of [pixels] (the work area); [eps] is how far each pixel looks. */
    fun telea(pixels: IntArray, w: Int, h: Int, mask: BooleanArray, eps: Int = 5): IntArray {
        val out = pixels.copyOf()
        val flag = ByteArray(w * h)
        val t = FloatArray(w * h)
        val heap = Heap()
        for (i in mask.indices) if (mask[i]) { flag[i] = INSIDE; t[i] = 1e6f }
        // The band: known pixels touching the hole.
        for (i in mask.indices) {
            if (mask[i]) continue
            val x = i % w; val y = i / w
            if ((x > 0 && mask[i - 1]) || (x < w - 1 && mask[i + 1]) || (y > 0 && mask[i - w]) || (y < h - 1 && mask[i + w])) {
                flag[i] = BAND; heap.push(0f, i)
            }
        }
        if (heap.size == 0) return out
        val dx = intArrayOf(-1, 1, 0, 0); val dy = intArrayOf(0, 0, -1, 1)
        while (heap.size > 0) {
            val i = heap.pop()
            if (flag[i] == KNOWN) continue
            flag[i] = KNOWN
            val x = i % w; val y = i / w
            for (d in 0..3) {
                val nx = x + dx[d]; val ny = y + dy[d]
                if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue
                val j = ny * w + nx
                if (flag[j] != INSIDE) continue
                val tj = minOf(solve(t, flag, w, h, nx - 1, ny, nx, ny - 1), solve(t, flag, w, h, nx + 1, ny, nx, ny - 1),
                    solve(t, flag, w, h, nx - 1, ny, nx, ny + 1), solve(t, flag, w, h, nx + 1, ny, nx, ny + 1))
                t[j] = tj
                out[j] = paint(out, t, flag, w, h, nx, ny, eps)
                flag[j] = BAND
                heap.push(tj, j)
            }
        }
        return out
    }

    /** The eikonal step: the distance at a pixel from two of its neighbours (|∇T| = 1). */
    private fun solve(t: FloatArray, flag: ByteArray, w: Int, h: Int, x1: Int, y1: Int, x2: Int, y2: Int): Float {
        fun at(x: Int, y: Int) = if (x < 0 || y < 0 || x >= w || y >= h || flag[y * w + x] == INSIDE) 1e6f else t[y * w + x]
        val a = at(x1, y1); val b = at(x2, y2)
        val m = minOf(a, b)
        if (a < 1e6f && b < 1e6f) {
            val r = sqrt(2f - (a - b) * (a - b))
            val s = (a + b - r) / 2f
            if (s >= a && s >= b) return s
            val s2 = (a + b + r) / 2f
            if (s2 >= a && s2 >= b) return s2
        }
        return m + 1f
    }

    /** One hole pixel from the known pixels within [eps]: weights for direction, distance and level (Telea). */
    private fun paint(px: IntArray, t: FloatArray, flag: ByteArray, w: Int, h: Int, x: Int, y: Int, eps: Int): Int {
        val i = y * w + x
        // The gradient of T at (x, y), from neighbours that are not still in the hole.
        fun tAt(xx: Int, yy: Int) = if (xx < 0 || yy < 0 || xx >= w || yy >= h || flag[yy * w + xx] == INSIDE) Float.NaN else t[yy * w + xx]
        val gx = diff(tAt(x - 1, y), t[i], tAt(x + 1, y)); val gy = diff(tAt(x, y - 1), t[i], tAt(x, y + 1))
        var sr = 0f; var sg = 0f; var sb = 0f; var sw = 0f
        for (yy in (y - eps).coerceAtLeast(0)..(y + eps).coerceAtMost(h - 1)) for (xx in (x - eps).coerceAtLeast(0)..(x + eps).coerceAtMost(w - 1)) {
            val j = yy * w + xx
            if (flag[j] == INSIDE || j == i) continue
            val rx = (x - xx).toFloat(); val ry = (y - yy).toFloat()
            val len2 = rx * rx + ry * ry
            if (len2 > eps * eps) continue
            val len = sqrt(len2)
            val dir = abs(rx * gx + ry * gy) / len + 1e-3f
            val dst = 1f / len2
            val lev = 1f / (1f + abs(t[j] - t[i]))
            val wgt = dir * dst * lev
            val c = px[j]
            sr += wgt * ((c shr 16) and 255); sg += wgt * ((c shr 8) and 255); sb += wgt * (c and 255); sw += wgt
        }
        if (sw <= 0f) return px[i]
        return (0xFF shl 24) or ((sr / sw + 0.5f).toInt().coerceIn(0, 255) shl 16) or ((sg / sw + 0.5f).toInt().coerceIn(0, 255) shl 8) or
            (sb / sw + 0.5f).toInt().coerceIn(0, 255)
    }

    private fun diff(before: Float, here: Float, after: Float): Float = when {
        !before.isNaN() && !after.isNaN() -> (after - before) / 2f
        !after.isNaN() -> after - here
        !before.isNaN() -> here - before
        else -> 0f
    }

    private fun bilinear(px: IntArray, w: Int, h: Int, fx: Float, fy: Float): Int {
        val x = fx.coerceIn(0f, (w - 1).toFloat()); val y = fy.coerceIn(0f, (h - 1).toFloat())
        val x0 = x.toInt(); val y0 = y.toInt(); val x1 = (x0 + 1).coerceAtMost(w - 1); val y1 = (y0 + 1).coerceAtMost(h - 1)
        val ax = x - x0; val ay = y - y0
        fun ch(s: Int): Int {
            val a = (px[y0 * w + x0] shr s) and 255; val b = (px[y0 * w + x1] shr s) and 255
            val c = (px[y1 * w + x0] shr s) and 255; val d = (px[y1 * w + x1] shr s) and 255
            return ((a * (1 - ax) + b * ax) * (1 - ay) + (c * (1 - ax) + d * ax) * ay + 0.5f).toInt().coerceIn(0, 255)
        }
        return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    /** A small binary min-heap of (distance, pixel). */
    private class Heap {
        private var keys = FloatArray(1024); private var vals = IntArray(1024)
        var size = 0; private set
        fun push(k: Float, v: Int) {
            if (size == keys.size) { keys = keys.copyOf(size * 2); vals = vals.copyOf(size * 2) }
            var i = size++
            while (i > 0) { val p = (i - 1) / 2; if (keys[p] <= k) break; keys[i] = keys[p]; vals[i] = vals[p]; i = p }
            keys[i] = k; vals[i] = v
        }
        fun pop(): Int {
            val top = vals[0]
            size--
            if (size > 0) {
                val k = keys[size]; val v = vals[size]
                var i = 0
                while (true) {
                    var c = 2 * i + 1
                    if (c >= size) break
                    if (c + 1 < size && keys[c + 1] < keys[c]) c++
                    if (keys[c] >= k) break
                    keys[i] = keys[c]; vals[i] = vals[c]; i = c
                }
                keys[i] = k; vals[i] = v
            }
            return top
        }
    }
}

/** Masks from what the finger or Arka marks (pure, tested). */
object Masks {
    /** Inside the closed polygon [points] (normalized 0..1) on a [w]×[h] picture, by the even–odd rule. */
    fun polygon(points: List<Pt>, w: Int, h: Int, into: BooleanArray = BooleanArray(w * h)): BooleanArray {
        if (points.size < 3) return into
        val xs = FloatArray(points.size) { points[it].x * w }; val ys = FloatArray(points.size) { points[it].y * h }
        val cuts = ArrayList<Float>()
        for (y in 0 until h) {
            val cy = y + 0.5f
            cuts.clear()
            for (k in points.indices) {
                val j = (k + 1) % points.size
                val (ya, yb) = ys[k] to ys[j]
                if ((ya <= cy && yb > cy) || (yb <= cy && ya > cy)) cuts += xs[k] + (cy - ya) / (yb - ya) * (xs[j] - xs[k])
            }
            cuts.sort()
            var c = 0
            while (c + 1 < cuts.size) {
                val from = (cuts[c] - 0.5f).toInt().coerceAtLeast(0) ; val to = (cuts[c + 1] - 0.5f).toInt().coerceAtMost(w - 1)
                for (x in from..to) if (x + 0.5f >= cuts[c] && x + 0.5f <= cuts[c + 1]) into[y * w + x] = true
                c += 2
            }
        }
        return into
    }

    /** Inside the [boxes] (normalized). */
    fun boxes(boxes: List<Box>, w: Int, h: Int, into: BooleanArray = BooleanArray(w * h)): BooleanArray {
        boxes.forEach { b ->
            for (y in (b.top * h).toInt() until (b.bottom * h).toInt().coerceAtMost(h)) for (x in (b.left * w).toInt() until (b.right * w).toInt().coerceAtMost(w)) into[y * w + x] = true
        }
        return into
    }

    /** [mask] grown by [r] pixels (so the edge of the object goes too). */
    fun grow(mask: BooleanArray, w: Int, h: Int, r: Int): BooleanArray {
        if (r <= 0) return mask.copyOf()
        val row = BooleanArray(mask.size)
        for (y in 0 until h) { var last = -1_000_000
            for (x in 0 until w) { if (mask[y * w + x]) last = x; if (x - last <= r) row[y * w + x] = true }
            last = 1_000_000
            for (x in w - 1 downTo 0) { if (mask[y * w + x]) last = x; if (last - x <= r) row[y * w + x] = true } }
        val out = BooleanArray(mask.size)
        for (x in 0 until w) { var last = -1_000_000
            for (y in 0 until h) { if (row[y * w + x]) last = y; if (y - last <= r) out[y * w + x] = true }
            last = 1_000_000
            for (y in h - 1 downTo 0) { if (row[y * w + x]) last = y; if (last - y <= r) out[y * w + x] = true } }
        return out
    }

    /** Share of the picture covered by [mask] (0..1). */
    fun coverage(mask: BooleanArray) = if (mask.isEmpty()) 0f else mask.count { it }.toFloat() / mask.size
}
