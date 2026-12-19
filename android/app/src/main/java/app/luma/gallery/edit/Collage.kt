package app.luma.gallery.edit

/** A collage's arrangement: [cells] in normalized coordinates, one per photo, in order. */
enum class CollageLayout(val cells: List<Box>) {
    SIDE(listOf(Box(0f, 0f, .5f, 1f), Box(.5f, 0f, 1f, 1f))),
    STACK(listOf(Box(0f, 0f, 1f, .5f), Box(0f, .5f, 1f, 1f))),
    ROW3(listOf(Box(0f, 0f, 1 / 3f, 1f), Box(1 / 3f, 0f, 2 / 3f, 1f), Box(2 / 3f, 0f, 1f, 1f))),
    BIG_LEFT(listOf(Box(0f, 0f, .6f, 1f), Box(.6f, 0f, 1f, .5f), Box(.6f, .5f, 1f, 1f))),
    BIG_TOP(listOf(Box(0f, 0f, 1f, .6f), Box(0f, .6f, .5f, 1f), Box(.5f, .6f, 1f, 1f))),
    GRID4(listOf(Box(0f, 0f, .5f, .5f), Box(.5f, 0f, 1f, .5f), Box(0f, .5f, .5f, 1f), Box(.5f, .5f, 1f, 1f))),
    BIG_TOP3(listOf(Box(0f, 0f, 1f, .6f), Box(0f, .6f, 1 / 3f, 1f), Box(1 / 3f, .6f, 2 / 3f, 1f), Box(2 / 3f, .6f, 1f, 1f))),
    TWO_THREE(listOf(Box(0f, 0f, .5f, .5f), Box(.5f, 0f, 1f, .5f), Box(0f, .5f, 1 / 3f, 1f), Box(1 / 3f, .5f, 2 / 3f, 1f), Box(2 / 3f, .5f, 1f, 1f))),
    GRID6(grid(2, 3)),
    GRID9(grid(3, 3));

    val count get() = cells.size
}

private fun grid(cols: Int, rows: Int) = (0 until rows).flatMap { r ->
    (0 until cols).map { c -> Box(c.toFloat() / cols, r.toFloat() / rows, (c + 1f) / cols, (r + 1f) / rows) }
}

/** Pure rules of «Collage» (tested): which layouts fit, where each photo goes and what part of it is shown. */
object Collages {
    const val MIN = 2
    const val MAX = 9
    /** The longer side of a saved collage, in pixels. */
    const val SIDE_PX = 2400

    /** The layouts for [count] photos: those with exactly that many cells, else the smallest bigger one (blank cells stay background). */
    fun layoutsFor(count: Int): List<CollageLayout> {
        if (count !in MIN..MAX) return emptyList()
        return CollageLayout.entries.filter { it.count == count }
            .ifEmpty { CollageLayout.entries.filter { it.count > count }.groupBy { it.count }.minBy { it.key }.value }
    }

    /** Each cell in pixels on a [w]×[h] canvas, [gap] pixels between cells and around them. */
    fun cells(layout: CollageLayout, w: Int, h: Int, gap: Float): List<FloatArray> = layout.cells.map { b ->
        val l = b.left * w + (if (b.left == 0f) gap else gap / 2); val t = b.top * h + (if (b.top == 0f) gap else gap / 2)
        val r = b.right * w - (if (b.right == 1f) gap else gap / 2); val bo = b.bottom * h - (if (b.bottom == 1f) gap else gap / 2)
        floatArrayOf(l, t, r, bo)
    }

    /** The centred part of a [sw]×[sh] photo with the shape of a [cw]×[ch] cell (left, top, right, bottom). */
    fun centerCrop(sw: Int, sh: Int, cw: Float, ch: Float): IntArray {
        val target = cw / ch
        return if (sw.toFloat() / sh > target) { val w = (sh * target).toInt().coerceAtLeast(1); val l = (sw - w) / 2; intArrayOf(l, 0, l + w, sh) }
            else { val h = (sw / target).toInt().coerceAtLeast(1); val t = (sh - h) / 2; intArrayOf(0, t, sw, t + h) }
    }

    /** The canvas: square for most, wider for a row of three, taller for a stack. */
    fun canvas(layout: CollageLayout): Pair<Int, Int> = when (layout) {
        CollageLayout.ROW3, CollageLayout.SIDE -> SIDE_PX to SIDE_PX * 3 / 4
        CollageLayout.STACK, CollageLayout.GRID6 -> SIDE_PX * 3 / 4 to SIDE_PX
        else -> SIDE_PX to SIDE_PX
    }
}
