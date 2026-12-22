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

    /** «Ajustes» (every slider) and a filter at [strength]: the pixel part ([Tone]) first, then one colour matrix. */
    fun adjust(src: Bitmap, a: Adjust, filter: Filter = Filter.NONE, strength: Float = 1f): Bitmap {
        val base = if (a.needsPixels) fromPixels(Tone.pixels(pixels(src), src.width, src.height, a), src.width, src.height) else src
        return colors(base, ColorMath.combined(a, filter, strength))
    }

    /** Only the pixel part of «Ajustes» (the preview adds the colour matrix on screen). */
    fun tone(src: Bitmap, a: Adjust): Bitmap = fromPixels(Tone.pixels(pixels(src), src.width, src.height, a), src.width, src.height)

    /** «Enderezar»: turned by [degrees] around the middle and grown just enough that no corner is empty; same size. */
    fun straighten(src: Bitmap, degrees: Float): Bitmap {
        if (degrees == 0f) return src
        val out = createBitmap(src.width, src.height)
        val k = EditRules.straightenScale(src.width, src.height, degrees)
        Canvas(out).apply {
            translate(src.width / 2f, src.height / 2f); rotate(degrees); scale(k, k); translate(-src.width / 2f, -src.height / 2f)
            drawBitmap(src, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        }
        return out
    }

    /**
     * The faces Android's own detector finds ([android.media.FaceDetector], part of the system: no model in Luma),
     * in [src]'s pixels. Worked on a copy at most 640 pixels wide.
     */
    fun faces(src: Bitmap, max: Int = 5): List<Face> = runCatching {
        val k = minOf(1f, 640f / src.width)
        val w = ((src.width * k).toInt() / 2 * 2).coerceAtLeast(2); val h = (src.height * k).toInt().coerceAtLeast(1)
        val small = createBitmap(w, h, Bitmap.Config.RGB_565)
        Canvas(small).drawBitmap(src, null, android.graphics.Rect(0, 0, w, h), Paint(Paint.FILTER_BITMAP_FLAG))
        val found = arrayOfNulls<android.media.FaceDetector.Face>(max)
        val n = android.media.FaceDetector(w, h, max).findFaces(small, found)
        val sx = src.width.toFloat() / w; val sy = src.height.toFloat() / h
        found.take(n).filterNotNull().filter { it.confidence() >= 0.3f }.map { f ->
            val mid = android.graphics.PointF(); f.getMidPoint(mid)
            Face(mid.x * sx, mid.y * sy, f.eyesDistance() * sx)
        }
    }.getOrDefault(emptyList())

    /**
     * «Desenfoque de retrato»: the subject is [faces] (else an oval at [focus], normalized), plus [add] painted
     * strokes, minus [remove] ones; its edge is softened and the rest blurred for f-number [f] ([Bokeh]).
     */
    fun bokeh(src: Bitmap, f: Float, faces: List<Face>, focus: Pt?, add: List<Stroke> = emptyList(), remove: List<Stroke> = emptyList()): Bitmap {
        val w = src.width; val h = src.height
        val subject = subject(w, h, faces, focus, add, remove)
        return fromPixels(Bokeh.render(pixels(src), w, h, subject, f), w, h)
    }

    /** The subject mask of [bokeh], feathered (0..1 per pixel). */
    fun subject(w: Int, h: Int, faces: List<Face>, focus: Pt?, add: List<Stroke>, remove: List<Stroke>): FloatArray {
        val m = if (faces.isNotEmpty() && focus == null) Bokeh.subjectFromFaces(faces, w, h) else (focus ?: Pt(0.5f, 0.5f)).let { Bokeh.subjectAt(it.x, it.y, w, h) }
        if (add.isNotEmpty()) painted(add, w, h).forEachIndexed { i, on -> if (on) m[i] = 1f }
        if (remove.isNotEmpty()) painted(remove, w, h).forEachIndexed { i, on -> if (on) m[i] = 0f }
        return Bokeh.feather(m, w, h, (minOf(w, h) * 0.02f).toInt().coerceAtLeast(2))
    }

    /** Where [strokes] went, as a mask of a [w]×[h] picture. */
    fun painted(strokes: List<Stroke>, w: Int, h: Int): BooleanArray {
        val mask = createBitmap(w, h)
        strokes(Canvas(mask), strokes.map { it.copy(brush = Brush.PEN, color = 0xFF000000) }, w, h)
        val px = pixels(mask)
        return BooleanArray(px.size) { (px[it] ushr 24) > 40 }
    }

    fun fromPixels(px: IntArray, w: Int, h: Int): Bitmap = createBitmap(w, h).apply { setPixels(px, 0, w, 0, 0, w, h) }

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

    /** «Mosaico»: squares, blur or a pattern wherever the finger went (the eraser's marks are not drawn). [w]×[h] is where [picture] is drawn. */
    fun mosaic(canvas: Canvas, picture: Bitmap, strokes: List<Stroke>, w: Int, h: Int) {
        val short = minOf(picture.width, picture.height)
        strokes.filter { it.brush != Brush.ERASER && it.points.isNotEmpty() }.forEach { s ->
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = mosaicShader(picture, s.mosaic, EditRules.mosaicCell(short, s.size, s.mosaic), s.color, w, h)
                style = Paint.Style.STROKE; strokeWidth = s.size * minOf(w, h) * 3f
                strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
            }
            canvas.drawPath(path(s.points.map { it.x * w to it.y * h }), paint)
        }
    }

    /** «Mosaico» asked by Arka: the [boxes] (normalized) covered in [style]. */
    fun mosaicBoxes(src: Bitmap, boxes: List<Box>, style: MosaicStyle, color: Long): Bitmap = on(src) { c, w, h ->
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = mosaicShader(src, style, EditRules.mosaicCell(minOf(w, h), 0.014f, style), color, w, h) }
        boxes.forEach { b -> c.drawRect(b.left * w, b.top * h, b.right * w, b.bottom * h, paint) }
    }

    private fun mosaicShader(picture: Bitmap, style: MosaicStyle, cell: Int, color: Long, w: Int, h: Int): Shader {
        Patterns.tile(style, (cell * w / picture.width.toFloat()).toInt().coerceAtLeast(4), color)?.let { tile ->
            val side = kotlin.math.sqrt(tile.size.toDouble()).toInt()
            return BitmapShader(fromPixels(tile, side, side), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        }
        val look = if (style == MosaicStyle.BLUR) blurred(picture, cell, w, h) else blocky(picture, cell, w, h)
        return BitmapShader(look, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    }

    /** «Texto»: each text centred on its point, in its template, bold, italic and shadow as chosen. */
    fun texts(canvas: Canvas, items: List<TextItem>, w: Int, h: Int) {
        val short = minOf(w, h).toFloat()
        items.forEach { t ->
            val face = android.graphics.Typeface.create(if (t.template == TextTemplate.TYPE) android.graphics.Typeface.MONOSPACE else android.graphics.Typeface.DEFAULT,
                when { t.bold && t.italic -> android.graphics.Typeface.BOLD_ITALIC; t.bold -> android.graphics.Typeface.BOLD; t.italic -> android.graphics.Typeface.ITALIC; else -> android.graphics.Typeface.NORMAL })
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = t.color.toInt(); textSize = t.size * short; textAlign = Paint.Align.CENTER; typeface = face
                isFakeBoldText = t.bold && !face.isBold; textSkewX = if (t.italic && !face.isItalic) -0.22f else 0f
                if (t.shadow) setShadowLayer(textSize * 0.08f, 0f, textSize * 0.04f, 0x99000000.toInt())
            }
            val x = t.at.x * w; val y = t.at.y * h - (paint.ascent() + paint.descent()) / 2
            val half = paint.measureText(t.text) / 2; val pad = paint.textSize * 0.35f
            when (t.template) {
                TextTemplate.BOX -> {
                    canvas.drawRoundRect(RectF(x - half - pad, y + paint.ascent() - pad / 2, x + half + pad, y + paint.descent() + pad / 2), pad, pad,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = t.color.toInt() })
                    paint.color = EditRules.onColor(t.color).toInt(); paint.clearShadowLayer()
                }
                TextTemplate.BANNER -> canvas.drawRect(0f, y + paint.ascent() - pad / 2, w.toFloat(), y + paint.descent() + pad / 2,
                    Paint().apply { color = 0x99000000.toInt() })
                TextTemplate.OUTLINE -> { paint.style = Paint.Style.STROKE; paint.strokeWidth = paint.textSize * 0.06f }
                TextTemplate.GLOW -> canvas.drawText(t.text, x, y, Paint(paint).apply {
                    maskFilter = android.graphics.BlurMaskFilter(textSize * 0.25f, android.graphics.BlurMaskFilter.Blur.NORMAL); clearShadowLayer() })
                TextTemplate.PLAIN, TextTemplate.TYPE -> Unit
            }
            canvas.drawText(t.text, x, y, paint)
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

    /**
     * «Quitar objetos»: what [strokes] painted and inside the [lassos] (closed outlines, normalized) is rebuilt from
     * its surroundings by fast marching ([Inpaint]); the mask grows a little so the object's edge goes too.
     */
    fun fill(src: Bitmap, strokes: List<Stroke>, lassos: List<List<Pt>> = emptyList()): Bitmap {
        val w = src.width; val h = src.height
        val mask = if (strokes.isEmpty()) BooleanArray(w * h) else painted(strokes, w, h)
        lassos.forEach { Masks.polygon(it, w, h, mask) }
        return fromPixels(Inpaint.fill(pixels(src), w, h, Masks.grow(mask, w, h, (minOf(w, h) / 400).coerceAtLeast(1))), w, h)
    }

    /** «Quitar objetos» asked by Arka: the [boxes] and [polygons] (fractions of the photo) rebuilt from their surroundings. */
    fun fillBoxes(src: Bitmap, boxes: List<Box>, polygons: List<List<Pt>> = emptyList()): Bitmap {
        val w = src.width; val h = src.height
        val mask = Masks.boxes(boxes, w, h)
        polygons.forEach { Masks.polygon(it, w, h, mask) }
        return fromPixels(Inpaint.fill(pixels(src), w, h, mask), w, h)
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
        return Composition.suggest(Composition.energy(Composition.luminance(pixels(small)), w, h), w, h, a, count = 5, rules = CropRule.entries)
    }

    /** «HD ×2»: twice the pixels (bicubic, [Resample]) and an unsharp mask; not AI, it does not invent detail. */
    fun upscale(src: Bitmap, maxSide: Int = 4096): Bitmap {
        val k = minOf(2f, maxSide.toFloat() / maxOf(src.width, src.height))
        if (k <= 1f) return sharpen(src, 0.35f)
        val nw = (src.width * k).toInt(); val nh = (src.height * k).toInt()
        return fromPixels(Resample.upscale(pixels(src), src.width, src.height, nw, nh), nw, nh)
    }

    /** The picture in squares of [cell] pixels, at [w]×[h]; the last one is kept, so the preview does not redo it each frame. */
    private fun blocky(picture: Bitmap, cell: Int, w: Int, h: Int): Bitmap {
        val key = "${System.identityHashCode(picture)}:${picture.generationId}:$cell:$w:$h"
        lastBlocky?.let { (k, b) -> if (k == key) return b }
        val small = picture.scale((picture.width / cell).coerceAtLeast(1), (picture.height / cell).coerceAtLeast(1), filter = true)
        return small.scale(w, h, filter = false).also { lastBlocky = key to it }
    }
    private var lastBlocky: Pair<String, Bitmap>? = null

    /** The picture blurred (for the «Desenfoque» mosaic), at [w]×[h]; the last one is kept like [blocky]'s. */
    private fun blurred(picture: Bitmap, cell: Int, w: Int, h: Int): Bitmap {
        val key = "${System.identityHashCode(picture)}:${picture.generationId}:$cell:$w:$h"
        lastBlurred?.let { (k, b) -> if (k == key) return b }
        val k = minOf(1f, 400f / maxOf(picture.width, picture.height))
        val small = picture.scale((picture.width * k).toInt().coerceAtLeast(1), (picture.height * k).toInt().coerceAtLeast(1), filter = true)
        val soft = fromPixels(Blur.argb(pixels(small), small.width, small.height, (cell * k / 2).toInt().coerceAtLeast(2)), small.width, small.height)
        return soft.scale(w, h, filter = true).also { lastBlurred = key to it }
    }
    private var lastBlurred: Pair<String, Bitmap>? = null

    private fun path(pts: List<Pair<Float, Float>>) = Path().apply {
        pts.firstOrNull()?.let { (x, y) -> moveTo(x, y); if (pts.size == 1) lineTo(x + 0.1f, y) }
        pts.drop(1).forEach { (x, y) -> lineTo(x, y) }
    }

    fun pixels(src: Bitmap) = IntArray(src.width * src.height).also { src.getPixels(it, 0, src.width, 0, 0, src.width, src.height) }
}
