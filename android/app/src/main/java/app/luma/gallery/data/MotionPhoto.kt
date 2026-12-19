package app.luma.gallery.data

/**
 * «Foto en movimiento»: some cameras keep a short video at the end of the JPEG. Its start is found from the XMP
 * («MicroVideoOffset», or the length of the «MotionPhoto» item of the container), or else from the first MP4 «ftyp»
 * box after the picture. Pure, tested.
 */
object MotionPhoto {
    /** Where the video starts in [bytes], or null when the photo has none. */
    fun videoStart(bytes: ByteArray): Int? {
        val text = String(bytes, 0, minOf(bytes.size, 256 * 1024), Charsets.ISO_8859_1)
        Regex("MicroVideoOffset=\"(\\d+)\"").find(text)?.groupValues?.get(1)?.toIntOrNull()?.let { off ->
            val start = bytes.size - off
            if (start in 4 until bytes.size && isFtyp(bytes, start)) return start
        }
        Regex("Semantic=\"MotionPhoto\"[^>]*?Length=\"(\\d+)\"").find(text)?.groupValues?.get(1)?.toIntOrNull()?.let { len ->
            val start = bytes.size - len
            if (start in 4 until bytes.size && isFtyp(bytes, start)) return start
        }
        // The picture ends with FF D9; the video, if any, comes after it.
        var i = 2
        while (i < bytes.size - 8) {
            if (bytes[i + 4] == 'f'.code.toByte() && bytes[i + 5] == 't'.code.toByte() && bytes[i + 6] == 'y'.code.toByte() &&
                bytes[i + 7] == 'p'.code.toByte() && i >= 2 && afterJpegEnd(bytes, i)) return i
            i++
        }
        return null
    }

    /** «Quitar movimiento»: just the picture (everything before the video), or null when there is no video. */
    fun still(bytes: ByteArray): ByteArray? = videoStart(bytes)?.let { bytes.copyOfRange(0, it) }

    private fun isFtyp(b: ByteArray, at: Int) = at + 8 <= b.size && String(b, at + 4, 4, Charsets.ISO_8859_1) == "ftyp"

    /** An end-of-picture marker (FF D9) somewhere before [at]. */
    private fun afterJpegEnd(b: ByteArray, at: Int): Boolean {
        for (k in at - 1 downTo maxOf(1, at - 64)) if (b[k - 1] == 0xFF.toByte() && b[k] == 0xD9.toByte()) return true
        return false
    }
}
