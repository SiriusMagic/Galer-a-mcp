package app.luma.gallery.edit

/**
 * «Quitar objetos» without AI: the painted area is filled from its edges inwards, each pixel the average of the
 * neighbours already known (classic diffusion inpainting). Good for small things on plain backgrounds (a spot, a
 * wire, a stain); it does not invent texture. Pure, tested.
 */
object Fill {
    /** [pixels] with every pixel where [mask] is true rebuilt from around it. */
    fun fill(pixels: IntArray, w: Int, h: Int, mask: BooleanArray): IntArray {
        val out = pixels.copyOf()
        val unknown = mask.copyOf()
        var left = unknown.count { it }
        if (left == 0 || left == unknown.size) return out
        val ring = ArrayList<Int>()
        val values = ArrayList<Int>()
        while (left > 0) {
            ring.clear(); values.clear()
            for (i in unknown.indices) {
                if (!unknown[i]) continue
                val x = i % w; val y = i / w
                var r = 0; var g = 0; var b = 0; var n = 0
                for (dy in -1..1) for (dx in -1..1) {
                    if (dx == 0 && dy == 0) continue
                    val nx = x + dx; val ny = y + dy
                    if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue
                    val j = ny * w + nx
                    if (unknown[j]) continue
                    val c = out[j]; r += (c shr 16) and 255; g += (c shr 8) and 255; b += c and 255; n++
                }
                if (n > 0) { ring += i; values += (0xFF shl 24) or ((r / n) shl 16) or ((g / n) shl 8) or (b / n) }
            }
            if (ring.isEmpty()) break
            for (k in ring.indices) { out[ring[k]] = values[k]; unknown[ring[k]] = false }
            left -= ring.size
        }
        // A few smoothing passes over the filled area so the rings do not show.
        repeat(3) {
            for (i in mask.indices) if (mask[i]) {
                val x = i % w; val y = i / w
                var r = 0; var g = 0; var b = 0; var n = 0
                for (dy in -1..1) for (dx in -1..1) {
                    val nx = x + dx; val ny = y + dy
                    if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue
                    val c = out[ny * w + nx]; r += (c shr 16) and 255; g += (c shr 8) and 255; b += c and 255; n++
                }
                out[i] = (0xFF shl 24) or ((r / n) shl 16) or ((g / n) shl 8) or (b / n)
            }
        }
        return out
    }
}
