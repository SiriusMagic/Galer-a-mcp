package app.luma.gallery.edit

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * The photo editor's model and rules: pure Kotlin, no Android, with tests. Points are normalized to the picture being
 * edited (0..1 on each side), so they do not depend on the screen or on the picture's size.
 */

/** The editor's sections, in the order of the bottom bar. */
enum class Tool { STUDIO, CROP, ADJUST, FILTERS, DRAW, MOSAIC, TEXT, WATERMARK, ERASE, BLUR }

/** «Dibujar»: the eraser, free hand, dotted free hand, line, dashed line, arrow, oval and rectangle. */
enum class Brush(val shape: Boolean) {
    ERASER(false), PEN(false), DOTS(false), LINE(true), DASHED(true), ARROW(true), OVAL(true), RECT(true)
}

data class Pt(val x: Float, val y: Float)

/** «Mosaico»: small or big squares, a blur, or one of Luma's own patterns (stripes, dots, checks) in the chosen colour. */
enum class MosaicStyle(val key: String) { PIXEL("pixel"), COARSE("coarse"), BLUR("blur"), STRIPES("stripes"), DOTS("dots"), CHECKS("checks") }

/** One mark on the picture. [size] is a fraction of the picture's shorter side; [color] is 0xAARRGGBB. */
data class Stroke(val brush: Brush, val color: Long, val size: Float, val points: List<Pt>, val mosaic: MosaicStyle = MosaicStyle.PIXEL)

/** «Texto»: Luma's own looks. PLAIN letters; BOX on a rounded label; OUTLINE hollow; GLOW with a halo; BANNER on a band across; TYPE typewriter. */
enum class TextTemplate(val key: String) { PLAIN("plain"), BOX("box"), OUTLINE("outline"), GLOW("glow"), BANNER("banner"), TYPE("typewriter") }

/** A text on the picture; [at] is its centre and [size] a fraction of the picture's shorter side. */
data class TextItem(val text: String, val color: Long, val size: Float, val at: Pt, val bold: Boolean = true, val italic: Boolean = false,
    val shadow: Boolean = true, val template: TextTemplate = TextTemplate.PLAIN)

/** A part of the picture (normalized). */
data class Box(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width get() = right - left
    val height get() = bottom - top
    companion object { val FULL = Box(0f, 0f, 1f, 1f) }
}

/** «Recortar»: the frame's shape. [ratio] is width / height (null = free, or the photo's own for ORIGINAL). */
enum class Aspect(val ratio: Float?) {
    FREE(null), ORIGINAL(null), SQUARE(1f), R4_3(4f / 3f), R3_4(3f / 4f), R3_2(3f / 2f), R2_3(2f / 3f), R16_9(16f / 9f), R9_16(9f / 16f);
    /** width / height on a [w]×[h] photo; null only for FREE. */
    fun ratioFor(w: Int, h: Int): Float? = if (this == ORIGINAL) w.toFloat() / h else ratio
}

object EditRules {
    /** The five thicknesses of the slider (a fraction of the shorter side); the middle one is chosen at first. */
    val SIZES = listOf(0.004f, 0.008f, 0.014f, 0.022f, 0.034f)
    const val START_SIZE = 2

    /** The colours: white, then the rainbow of the screenshot (red first, chosen at first). */
    val COLORS = listOf(0xFFFFFFFF, 0xFFE8483F, 0xFFEB7262, 0xFFEE8E42, 0xFFF2CC57, 0xFFD7B45B, 0xFFDDF58C, 0xFFA8F0D2,
        0xFF86BDF7, 0xFF3D7DF2, 0xFF7B55E8, 0xFFE7B5F2, 0xFFD45AE6)
    const val START_COLOR = 1

    /** The two ends of an arrow's head at [to], coming from [from]; [length] in the same units as the points. */
    fun arrowHead(from: Pt, to: Pt, length: Float): Pair<Pt, Pt> {
        val angle = atan2(to.y - from.y, to.x - from.x)
        val spread = Math.toRadians(28.0)
        fun end(a: Double) = Pt((to.x - length * cos(a)).toFloat(), (to.y - length * sin(a)).toFloat())
        return end(angle - spread) to end(angle + spread)
    }

    /** The box between two corners, whatever direction the finger went. */
    fun boxOf(a: Pt, b: Pt) = Box(minOf(a.x, b.x), minOf(a.y, b.y), maxOf(a.x, b.x), maxOf(a.y, b.y))

    /** A free-hand point is kept only if it moved far enough from the last one (fewer points, same line). */
    fun addPoint(points: List<Pt>, p: Pt, minStep: Float = 0.002f): List<Pt> {
        val last = points.lastOrNull() ?: return listOf(p.clamped())
        return if (hypot(p.x - last.x, p.y - last.y) < minStep) points else points + p.clamped()
    }

    /** A shape keeps only its first point and where the finger is now. */
    fun dragShape(points: List<Pt>, p: Pt): List<Pt> = listOf(points.firstOrNull() ?: p.clamped(), p.clamped())

    /** The eraser removes every mark it touches; [radius] is the eraser's half size. */
    fun erase(strokes: List<Stroke>, path: List<Pt>, radius: Float): List<Stroke> =
        strokes.filterNot { s -> s.brush != Brush.ERASER && touches(s, path, radius + s.size / 2) }

    private fun touches(s: Stroke, path: List<Pt>, r: Float): Boolean {
        val marks = if (s.brush.shape && s.points.size >= 2) outline(s) else s.points
        val pieces = if (marks.size == 1) listOf(marks[0] to marks[0]) else marks.zipWithNext()
        return path.any { e -> pieces.any { (a, b) -> distance(e, a, b) <= r } }
    }

    /** How far [p] is from the segment [a]–[b]. */
    fun distance(p: Pt, a: Pt, b: Pt): Float {
        val dx = b.x - a.x; val dy = b.y - a.y
        val len = dx * dx + dy * dy
        val t = if (len == 0f) 0f else (((p.x - a.x) * dx + (p.y - a.y) * dy) / len).coerceIn(0f, 1f)
        return hypot(p.x - (a.x + t * dx), p.y - (a.y + t * dy))
    }

    /** A shape's edge as a line through its corners (for the eraser): the segment, or the four sides of its box. */
    private fun outline(s: Stroke): List<Pt> {
        val (a, b) = s.points.first() to s.points.last()
        val box = boxOf(a, b)
        return if (s.brush == Brush.LINE || s.brush == Brush.DASHED || s.brush == Brush.ARROW) listOf(a, b)
            else listOf(Pt(box.left, box.top), Pt(box.right, box.top), Pt(box.right, box.bottom), Pt(box.left, box.bottom), Pt(box.left, box.top))
    }

    /** The biggest centred frame of [aspect] inside a picture of [w]×[h] pixels (normalized). */
    fun frame(aspect: Aspect, w: Int, h: Int): Box {
        val ratio = aspect.ratioFor(w, h) ?: return Box.FULL
        val picture = w.toFloat() / h
        return if (ratio > picture) { val hh = picture / ratio; Box(0f, (1 - hh) / 2, 1f, (1 + hh) / 2) }
            else { val ww = ratio / picture; Box((1 - ww) / 2, 0f, (1 + ww) / 2, 1f) }
    }

    /** Moves one corner of a free frame to [p], keeping it inside the picture and at least [min] wide and tall. */
    fun dragCorner(box: Box, corner: Int, p: Pt, min: Float = 0.08f): Box {
        val x = p.x.coerceIn(0f, 1f); val y = p.y.coerceIn(0f, 1f)
        return when (corner) {
            0 -> box.copy(left = x.coerceAtMost(box.right - min), top = y.coerceAtMost(box.bottom - min))
            1 -> box.copy(right = x.coerceAtLeast(box.left + min), top = y.coerceAtMost(box.bottom - min))
            2 -> box.copy(right = x.coerceAtLeast(box.left + min), bottom = y.coerceAtLeast(box.top + min))
            else -> box.copy(left = x.coerceAtMost(box.right - min), bottom = y.coerceAtLeast(box.top + min))
        }
    }

    /**
     * Moves one corner of a frame whose shape is fixed: the opposite corner stays, the size follows the finger and
     * the shape stays [ratio] (width / height in pixels) on a [w]×[h] picture, inside it and at least [min] wide.
     */
    fun dragCornerLocked(box: Box, corner: Int, p: Pt, ratio: Float, w: Int, h: Int, min: Float = 0.08f): Box {
        val ox = if (corner == 0 || corner == 3) box.right else box.left
        val oy = if (corner == 0 || corner == 1) box.bottom else box.top
        val sx = if (corner == 0 || corner == 3) -1f else 1f; val sy = if (corner == 0 || corner == 1) -1f else 1f
        val rn = ratio * h / w                                  // width / height in normalized units
        val roomW = if (sx < 0) ox else 1f - ox; val roomH = if (sy < 0) oy else 1f - oy
        var bw = maxOf(kotlin.math.abs(p.x - ox), kotlin.math.abs(p.y - oy) * rn)
        bw = bw.coerceAtMost(minOf(roomW, roomH * rn)).coerceAtLeast(minOf(min, roomW, roomH * rn))
        val bh = bw / rn
        val x2 = ox + sx * bw; val y2 = oy + sy * bh
        return Box(minOf(ox, x2), minOf(oy, y2), maxOf(ox, x2), maxOf(oy, y2))
    }

    /** «Enderezar»: the limits of the ruler, in degrees. */
    const val MAX_STRAIGHTEN = 45f

    /**
     * How much a [w]×[h] picture turned by [degrees] must grow so the same frame has no empty corners:
     * max(cos + (h / w)·sin, (w / h)·sin + cos) of the angle.
     */
    fun straightenScale(w: Int, h: Int, degrees: Float): Float {
        val a = Math.toRadians(kotlin.math.abs(degrees.coerceIn(-MAX_STRAIGHTEN, MAX_STRAIGHTEN)).toDouble())
        val c = cos(a).toFloat(); val s = sin(a).toFloat()
        return maxOf(c + h.toFloat() / w * s, w.toFloat() / h * s + c)
    }

    /** The side of a mosaic square for [style] (COARSE is bigger); patterns use it as their tile. */
    fun mosaicCell(shortSide: Int, size: Float, style: MosaicStyle): Int =
        if (style == MosaicStyle.COARSE) (mosaicCell(shortSide, size) * 2.5f).toInt() else mosaicCell(shortSide, size)

    /** Black or white, whichever reads better on [color] (0xAARRGGBB); for a text label. */
    fun onColor(color: Long): Long {
        val c = color.toInt()
        return if (Pixels.luma(c) > 150) 0xFF111111 else 0xFFFFFFFF
    }

    /** Moves the whole frame by ([dx], [dy]) without leaving the picture. */
    fun moveFrame(box: Box, dx: Float, dy: Float): Box {
        val x = dx.coerceIn(-box.left, 1 - box.right); val y = dy.coerceIn(-box.top, 1 - box.bottom)
        return Box(box.left + x, box.top + y, box.right + x, box.bottom + y)
    }

    /** Pixel size of the picture after a quarter turn. */
    fun turned(w: Int, h: Int, quarterTurns: Int) = if (Math.floorMod(quarterTurns, 2) == 1) h to w else w to h

    /** The side of a mosaic square, in pixels, for a picture whose shorter side is [shortSide]. */
    fun mosaicCell(shortSide: Int, size: Float): Int = (shortSide * size * 1.6f).toInt().coerceAtLeast(6)

    /** A text that is only spaces is not added; long ones are cut. */
    fun cleanText(text: String): String? = text.trim().take(120).ifEmpty { null }

    private fun Pt.clamped() = Pt(x.coerceIn(0f, 1f), y.coerceIn(0f, 1f))
}
