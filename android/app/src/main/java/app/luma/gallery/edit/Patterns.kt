package app.luma.gallery.edit

/** «Mosaico» patterns drawn by Luma: one square tile of [side] pixels in [color] over a darker version of it. Pure, tested. */
object Patterns {
    /** The tile for a pattern style (null for PIXEL, COARSE and BLUR, which come from the photo). */
    fun tile(style: MosaicStyle, side: Int, color: Long): IntArray? {
        val n = side.coerceAtLeast(4)
        val ink = (color or 0xFF000000).toInt()
        val back = darker(ink)
        return when (style) {
            MosaicStyle.STRIPES -> IntArray(n * n) { i -> val x = i % n; val y = i / n; if (Math.floorMod(x + y, n) < n / 2) ink else back }
            MosaicStyle.DOTS -> IntArray(n * n) { i ->
                val x = i % n - (n - 1) / 2f; val y = i / n - (n - 1) / 2f
                if (x * x + y * y <= (n * 0.32f) * (n * 0.32f)) ink else back
            }
            MosaicStyle.CHECKS -> IntArray(n * n) { i -> val x = i % n; val y = i / n; if ((x < n / 2) == (y < n / 2)) ink else back }
            else -> null
        }
    }

    /** [argb] at 45 % of its light. */
    fun darker(argb: Int): Int {
        fun ch(s: Int) = (((argb shr s) and 255) * 0.45f).toInt()
        return (argb and -0x1000000) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }
}
