package app.luma.gallery.data

/** «Exportar a PDF»: which photos become pages and in what order (pure, tested). */
object PdfPages {
    /** At most this many pages in one PDF (each page holds a 1600 px copy of the photo). */
    const val MAX = 50

    /** The photos of [items] (videos are skipped), the first [MAX]. */
    fun pick(items: List<Media>): List<Media> = items.filterNot { it.isVideo }.take(MAX)

    /** How many of [items] are left out by the limit (videos do not count). */
    fun leftOut(items: List<Media>): Int = (items.count { !it.isVideo } - MAX).coerceAtLeast(0)

    /** The page at [from] put at [to] (dragging or ↑ ↓); out-of-range positions change nothing. */
    fun move(pages: List<Media>, from: Int, to: Int): List<Media> {
        if (from !in pages.indices) return pages
        return pages.toMutableList().apply { add(to.coerceIn(0, pages.lastIndex), removeAt(from)) }
    }

    /** Where a page dragged from [from] by [offsetPx] lands, rows being [rowPx] tall. */
    fun dropAt(from: Int, offsetPx: Float, rowPx: Float, count: Int): Int =
        if (rowPx <= 0f) from else (from + Math.round(offsetPx / rowPx)).coerceIn(0, count - 1)
}
