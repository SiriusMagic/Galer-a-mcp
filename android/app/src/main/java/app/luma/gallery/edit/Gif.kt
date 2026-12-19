package app.luma.gallery.edit

import java.io.ByteArrayOutputStream

/**
 * «Exportar GIF»: Luma's own GIF89a encoder (pure, tested). One palette of up to 256 colours for all frames (median
 * cut over a sample of their pixels), LZW compression and an endless loop.
 */
object Gif {
    /** The longest a GIF can last, and its frames per second. */
    const val MAX_MS = 5_000L
    const val FPS = 10

    /** When to take each frame (ms from the start of the video) for the part [startMs]..[endMs] (cut to [MAX_MS]). */
    fun frameTimes(startMs: Long, endMs: Long): List<Long> {
        val end = minOf(endMs, startMs + MAX_MS)
        val step = 1000L / FPS
        return generateSequence(startMs) { it + step }.takeWhile { it < end }.toList().ifEmpty { listOf(startMs) }
    }

    /** [frames] (each 0xAARRGGBB, [w]×[h]) as a GIF shown [delayMs] each. */
    fun encode(frames: List<IntArray>, w: Int, h: Int, delayMs: Int = 1000 / FPS): ByteArray {
        require(frames.isNotEmpty() && w in 1..65535 && h in 1..65535)
        val palette = palette(frames)
        val out = ByteArrayOutputStream()
        out.write("GIF89a".toByteArray())
        short(out, w); short(out, h)
        out.write(0xF7); out.write(0); out.write(0) // global table of 256 colours
        for (i in 0 until 256) { val c = palette.getOrElse(i) { 0 }; out.write((c shr 16) and 255); out.write((c shr 8) and 255); out.write(c and 255) }
        // Loop forever (application extension NETSCAPE2.0).
        out.write(byteArrayOf(0x21, 0xFF.toByte(), 11) + "NETSCAPE2.0".toByteArray() + byteArrayOf(3, 1, 0, 0, 0))
        val lookup = HashMap<Int, Int>()
        frames.forEach { frame ->
            out.write(byteArrayOf(0x21, 0xF9.toByte(), 4, 0)); short(out, (delayMs / 10).coerceAtLeast(2)); out.write(0); out.write(0)
            out.write(0x2C); short(out, 0); short(out, 0); short(out, w); short(out, h); out.write(0)
            val indices = ByteArray(w * h) { i -> val c = frame[i] and 0xFFFFFF; lookup.getOrPut(c shr 3 and 0x1F1F1F) { nearest(palette, c) }.toByte() }
            out.write(8)
            blocks(out, lzw(indices, 8))
        }
        out.write(0x3B)
        return out.toByteArray()
    }

    /** Median cut: split the sampled colours along their widest channel until there are 256 boxes; each gives its mean. */
    fun palette(frames: List<IntArray>, max: Int = 256): IntArray {
        val sample = ArrayList<Int>()
        val total = frames.sumOf { it.size }
        val step = (total / 60_000).coerceAtLeast(1)
        var k = 0
        frames.forEach { f -> for (c in f) { if (k++ % step == 0) sample += c and 0xFFFFFF } }
        var boxes = listOf(sample.toIntArray())
        while (boxes.size < max) {
            val (i, box) = boxes.withIndex().filter { it.value.size > 1 }.maxByOrNull { range(it.value).second } ?: break
            if (range(box).second == 0) break
            val shift = range(box).first
            val sorted = box.sortedBy { (it shr shift) and 255 }
            boxes = boxes.toMutableList().apply { removeAt(i); add(sorted.subList(0, sorted.size / 2).toIntArray()); add(sorted.subList(sorted.size / 2, sorted.size).toIntArray()) }
        }
        return boxes.filter { it.isNotEmpty() }.map { b ->
            val r = b.sumOf { (it shr 16) and 255 } / b.size; val g = b.sumOf { (it shr 8) and 255 } / b.size; val bl = b.sumOf { it and 255 } / b.size
            (r shl 16) or (g shl 8) or bl
        }.toIntArray()
    }

    /** The channel (as a shift) where [box] spreads the most, and how much. */
    private fun range(box: IntArray): Pair<Int, Int> = intArrayOf(16, 8, 0).map { s ->
        var lo = 255; var hi = 0
        box.forEach { val v = (it shr s) and 255; if (v < lo) lo = v; if (v > hi) hi = v }
        s to hi - lo
    }.maxBy { it.second }

    fun nearest(palette: IntArray, c: Int): Int {
        var best = 0; var bestD = Int.MAX_VALUE
        for (i in palette.indices) {
            val p = palette[i]
            val dr = ((p shr 16) and 255) - ((c shr 16) and 255); val dg = ((p shr 8) and 255) - ((c shr 8) and 255); val db = (p and 255) - (c and 255)
            val d = 2 * dr * dr + 4 * dg * dg + 3 * db * db
            if (d < bestD) { bestD = d; best = i }
        }
        return best
    }

    /** GIF's LZW: variable-width codes (LSB first), a clear code when the table is full. */
    fun lzw(indices: ByteArray, minSize: Int): ByteArray {
        val clear = 1 shl minSize; val end = clear + 1
        val out = ByteArrayOutputStream()
        var bits = 0L; var count = 0
        var size = minSize + 1
        fun emit(code: Int) {
            bits = bits or (code.toLong() shl count); count += size
            while (count >= 8) { out.write((bits and 0xFF).toInt()); bits = bits ushr 8; count -= 8 }
        }
        val table = HashMap<Long, Int>()
        var next = end + 1
        emit(clear)
        var prefix = indices[0].toInt() and 0xFF
        for (i in 1 until indices.size) {
            val k = indices[i].toInt() and 0xFF
            val key = (prefix.toLong() shl 8) or k.toLong()
            val found = table[key]
            if (found != null) { prefix = found; continue }
            emit(prefix)
            if (next < 4096) {
                table[key] = next++
                if (next > (1 shl size) && size < 12) size++
            } else { emit(clear); table.clear(); next = end + 1; size = minSize + 1 }
            prefix = k
        }
        emit(prefix); emit(end)
        if (count > 0) out.write((bits and 0xFF).toInt())
        return out.toByteArray()
    }

    private fun blocks(out: ByteArrayOutputStream, data: ByteArray) {
        var i = 0
        while (i < data.size) { val n = minOf(255, data.size - i); out.write(n); out.write(data, i, n); i += n }
        out.write(0)
    }

    private fun short(out: ByteArrayOutputStream, v: Int) { out.write(v and 255); out.write((v shr 8) and 255) }
}
