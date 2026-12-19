package app.luma.gallery.edit

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.DashPathEffect
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.net.Uri
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale

/**
 * Everything the editor draws, with Android's Canvas. The same functions paint the preview on screen and the saved
 * picture, so what is seen is what is saved. Each section works on the current picture and returns a new one.
 */
object Render {
    /** The biggest side the editor works with (enough for the phone's screen and for sharing; keeps memory low). */
    const val MAX_SIDE = 2560

    /** Reads [uri] turned the right way up (EXIF), at most [maxSide] pixels on its longer side, ready to draw on. */
    fun load(resolver: ContentResolver, uri: Uri, maxSide: Int = MAX_SIDE): Bitmap =
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
            val (w, h) = info.size.width to info.size.height
            val scale = minOf(1f, maxSide.toFloat() / maxOf(w, h))
            if (scale < 1f) decoder.setTargetSize((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1))
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.isMutableRequired = true
        }

    /** «Recortar»: the [box] part, turned [quarterTurns] times clockwise and mirrored if [flip]. */
    fun crop(src: Bitmap, box: Box, quarterTurns: Int, flip: Boolean): Bitmap {
        val x = (box.left * src.width).toInt().coerceIn(0, src.width - 1)
        val y = (box.top * src.height).toInt().coerceIn(0, src.height - 1)
        val w = (box.width * src.width).toInt().coerceIn(1, src.width - x)
        val h = (box.height * src.height).toInt().coerceIn(1, src.height - y)
        val m = Matrix().apply { if (flip) postScale(-1f, 1f); postRotate(90f * Math.floorMod(quarterTurns, 4)) }
        return Bitmap.createBitmap(src, x, y, w, h, m, true)
    }

    /** «Ajustes», «Filtros» and «Mejorar»: the colours through [matrix]. */
    fun colors(src: Bitmap, matrix: FloatArray): Bitmap {
        val out = createBitmap(src.width, src.height)
        Canvas(out).drawBitmap(src, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = ColorMatrixColorFilter(ColorMatrix(matrix)) })
        return out
    }

    /** «Mejorar»: the light stretched by the picture's own histogram, all on the phone. */
    fun enhance(src: Bitmap): Bitmap = colors(src, ColorMath.autoEnhance(Pixels.histogram(pixels(src), step = 7)))

    /** «Nitidez». */
    fun sharpen(src: Bitmap, amount: Float = 0.6f): Bitmap {
        val out = createBitmap(src.width, src.height)
        out.setPixels(Pixels.sharpen(pixels(src), src.width, src.height, amount), 0, src.width, 0, 0, src.width, src.height)
        return out
    }

    /** A copy of [src] with [paint] applied by [draw] (marks, mosaic or text). */
    fun on(src: Bitmap, draw: (Canvas, Int, Int) -> Unit): Bitmap {
        val out = src.copy(Bitmap.Config.ARGB_8888, true)
        draw(Canvas(out), out.width, out.height)
        return out
    }

    /** «Dibujar»: the marks, on a canvas of [w]×[h] (the picture, or its place on screen). */
    fun strokes(canvas: Canvas, strokes: List<Stroke>, w: Int, h: Int) {
        val short = minOf(w, h).toFloat()
        strokes.filter { it.brush != Brush.ERASER && it.points.isNotEmpty() }.forEach { s ->
            val width = (s.size * short).coerceAtLeast(1f)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = s.color.toInt(); style = Paint.Style.STROKE; strokeWidth = width
                strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
                pathEffect = when (s.brush) {
                    Brush.DOTS -> DashPathEffect(floatArrayOf(0.1f, width * 2.2f), 0f)
                    Brush.DASHED -> DashPathEffect(floatArrayOf(width * 3f, width * 2.2f), 0f)
                    else -> null
                }
            }
            val pts = s.points.map { it.x * w to it.y * h }
            val (ax, ay) = pts.first(); val (bx, by) = pts.last()
            when (s.brush) {
                Brush.PEN, Brush.DOTS -> canvas.drawPath(path(pts), paint)
                Brush.LINE, Brush.DASHED -> canvas.drawLine(ax, ay, bx, by, paint)
                Brush.ARROW -> {
                    canvas.drawLine(ax, ay, bx, by, paint)
                    val (p, q) = EditRules.arrowHead(Pt(ax, ay), Pt(bx, by), width * 3.5f + short * 0.02f)
                    canvas.drawPath(Path().apply { moveTo(p.x, p.y); lineTo(bx, by); lineTo(q.x, q.y) }, paint)
                }
                Brush.OVAL -> canvas.drawOval(RectF(minOf(ax, bx), minOf(ay, by), maxOf(ax, bx), maxOf(ay, by)), paint)
                Brush.RECT -> canvas.drawRect(RectF(minOf(ax, bx), minOf(ay, by), maxOf(ax, bx), maxOf(ay, by)), paint)
                Brush.ERASER -> Unit
            }
        }
    }

    /** «Mosaico»: big squares of [picture] wherever the finger went. [w]×[h] is where [picture] is drawn. */
    fun mosaic(canvas: Canvas, picture: Bitmap, strokes: List<Stroke>, w: Int, h: Int) {
        if (strokes.isEmpty()) return
        val short = minOf(picture.width, picture.height)
        strokes.forEach { s ->
            val blocky = blocky(picture, EditRules.mosaicCell(short, s.size), w, h)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = BitmapShader(blocky, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                style = Paint.Style.STROKE; strokeWidth = s.size * minOf(w, h) * 3f
                strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
            }
            canvas.drawPath(path(s.points.map { it.x * w to it.y * h }), paint)
        }
    }

    /** «Texto»: each text centred on its point, with a soft shadow so it reads on any photo. */
    fun texts(canvas: Canvas, items: List<TextItem>, w: Int, h: Int) {
        val short = minOf(w, h).toFloat()
        items.forEach { t ->
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = t.color.toInt(); textSize = t.size * short; textAlign = Paint.Align.CENTER
                isFakeBoldText = true; setShadowLayer(textSize * 0.08f, 0f, textSize * 0.04f, 0x99000000.toInt())
            }
            canvas.drawText(t.text, t.at.x * w, t.at.y * h - (paint.ascent() + paint.descent()) / 2, paint)
        }
    }

    /** «Marca de agua»: [words] at [mark]'s place, with a soft shadow. */
    fun watermark(canvas: Canvas, mark: Mark, words: String, w: Int, h: Int) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = mark.color.toInt(); alpha = (mark.opacity.coerceIn(0.1f, 1f) * 255).toInt()
            textSize = mark.size * minOf(w, h); setShadowLayer(textSize * 0.12f, 0f, textSize * 0.05f, 0x88000000.toInt())
        }
        val (x, y) = Watermarks.anchor(mark.place, w, h, paint.measureText(words), -paint.ascent(), paint.descent())
        canvas.drawText(words, x, y, paint)
    }

    /** «Collage»: [photos] in [layout]'s cells (centre-cropped), [gap] (fraction of the shorter side) of [background]. */
    fun collage(photos: List<Bitmap>, layout: CollageLayout, gap: Float = 0.012f, background: Int = -1): Bitmap {
        val (w, h) = Collages.canvas(layout)
        val out = createBitmap(w, h)
        val canvas = Canvas(out)
        canvas.drawColor(background)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        Collages.cells(layout, w, h, gap * minOf(w, h)).zip(photos).forEach { (cell, photo) ->
            val src = Collages.centerCrop(photo.width, photo.height, cell[2] - cell[0], cell[3] - cell[1])
            canvas.drawBitmap(photo, android.graphics.Rect(src[0], src[1], src[2], src[3]), RectF(cell[0], cell[1], cell[2], cell[3]), paint)
        }
        return out
    }

    /** «Escanear documento»: the page inside [corners] (normalized) straightened and cleaned as [mode] says. */
    fun scan(src: Bitmap, corners: List<Pt>, mode: ScanMode): Bitmap? {
        val px = corners.map { Pt(it.x * (src.width - 1), it.y * (src.height - 1)) }
        val (pw, ph) = DocScan.pageSize(px)
        val scale = minOf(1f, MAX_SIDE.toFloat() / maxOf(pw, ph))
        val ow = (pw * scale).toInt().coerceAtLeast(8); val oh = (ph * scale).toInt().coerceAtLeast(8)
        val page = DocScan.warp(pixels(src), src.width, src.height, px, ow, oh) ?: return null
        return createBitmap(ow, oh).apply { setPixels(DocScan.clean(page, ow, oh, mode), 0, ow, 0, 0, ow, oh) }
    }

    /** The page's corners guessed from a small copy of [src] (or a frame just inside the edges). */
    fun guessCorners(src: Bitmap): List<Pt> {
        val k = 200f / maxOf(src.width, src.height)
        val small = src.scale((src.width * k).toInt().coerceAtLeast(8), (src.height * k).toInt().coerceAtLeast(8))
        return DocScan.corners(pixels(small), small.width, small.height) ?: DocScan.FULL
    }

    /** «Quitar objetos»: what [strokes] painted is rebuilt from its surroundings ([Fill]). */
    fun fill(src: Bitmap, strokes: List<Stroke>): Bitmap {
        val mask = createBitmap(src.width, src.height)
        strokes(Canvas(mask), strokes.map { it.copy(brush = Brush.PEN, color = 0xFF000000) }, src.width, src.height)
        val painted = pixels(mask)
        val filled = Fill.fill(pixels(src), src.width, src.height, BooleanArray(painted.size) { (painted[it] ushr 24) > 40 })
        return createBitmap(src.width, src.height).apply { setPixels(filled, 0, src.width, 0, 0, src.width, src.height) }
    }

    /** «Quitar objetos» asked by Arka: the [boxes] (fractions of the photo) rebuilt from their surroundings. */
    fun fillBoxes(src: Bitmap, boxes: List<Box>): Bitmap {
        val w = src.width; val h = src.height
        val mask = BooleanArray(w * h)
        boxes.forEach { b ->
            for (y in (b.top * h).toInt() until (b.bottom * h).toInt().coerceAtMost(h)) for (x in (b.left * w).toInt() until (b.right * w).toInt().coerceAtMost(w)) mask[y * w + x] = true
        }
        val filled = Fill.fill(pixels(src), w, h, mask)
        return createBitmap(w, h).apply { setPixels(filled, 0, w, 0, 0, w, h) }
    }

    /** «Ampliar»: a bigger canvas of shape [ratio] (null: 10 % more each side) whose borders mirror the photo ([Expand]). */
    fun expand(src: Bitmap, ratio: Float?): Bitmap {
        val m = Expand.margins(src.width, src.height, ratio)
        val out = Expand.mirror(pixels(src), src.width, src.height, m)
        val w = src.width + m.left + m.right
        return createBitmap(w, src.height + m.top + m.bottom).apply { setPixels(out, 0, w, 0, 0, w, height) }
    }

    /** «Encuadre sugerido»: the best crops of shape [aspect] (null: the photo's), worked out on a small copy ([Composition]). */
    fun suggestCrops(src: Bitmap, aspect: Float?): List<CropIdea> {
        val k = Composition.GRID.toFloat() / maxOf(src.width, src.height)
        val w = (src.width * k).toInt().coerceAtLeast(4); val h = (src.height * k).toInt().coerceAtLeast(4)
        val small = src.scale(w, h)
        val photo = src.width.toFloat() / src.height
        // The small copy is not exactly the photo's shape: the crop's shape is kept as a share of the photo's.
        val a = aspect?.let { it / photo * (w.toFloat() / h) }
        return Composition.suggest(Composition.energy(Composition.luminance(pixels(small)), w, h), w, h, a)
    }

    /** «HD ×2»: twice the pixels (smooth scaling) and a touch of sharpness; not AI, it does not invent detail. */
    fun upscale(src: Bitmap, maxSide: Int = 4096): Bitmap {
        val k = minOf(2f, maxSide.toFloat() / maxOf(src.width, src.height))
        if (k <= 1f) return sharpen(src, 0.35f)
        return sharpen(src.scale((src.width * k).toInt(), (src.height * k).toInt(), filter = true), 0.35f)
    }

    /** The picture in squares of [cell] pixels, at [w]×[h]; the last one is kept, so the preview does not redo it each frame. */
    private fun blocky(picture: Bitmap, cell: Int, w: Int, h: Int): Bitmap {
        val key = "${System.identityHashCode(picture)}:${picture.generationId}:$cell:$w:$h"
        lastBlocky?.let { (k, b) -> if (k == key) return b }
        val small = picture.scale((picture.width / cell).coerceAtLeast(1), (picture.height / cell).coerceAtLeast(1), filter = true)
        return small.scale(w, h, filter = false).also { lastBlocky = key to it }
    }
    private var lastBlocky: Pair<String, Bitmap>? = null

    private fun path(pts: List<Pair<Float, Float>>) = Path().apply {
        pts.firstOrNull()?.let { (x, y) -> moveTo(x, y); if (pts.size == 1) lineTo(x + 0.1f, y) }
        pts.drop(1).forEach { (x, y) -> lineTo(x, y) }
    }

    fun pixels(src: Bitmap) = IntArray(src.width * src.height).also { src.getPixels(it, 0, src.width, 0, 0, src.width, src.height) }
}
