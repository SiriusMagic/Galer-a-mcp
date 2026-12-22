package app.luma.gallery.ui.edit

import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.graphics.scale
import app.luma.gallery.edit.Adjust
import app.luma.gallery.edit.AdjustKind
import app.luma.gallery.edit.Aspect
import app.luma.gallery.edit.Bokeh
import app.luma.gallery.edit.Box
import app.luma.gallery.edit.Brush
import app.luma.gallery.edit.ColorMath
import app.luma.gallery.edit.EditRules
import app.luma.gallery.edit.Face
import app.luma.gallery.edit.Filter
import app.luma.gallery.edit.MosaicStyle
import app.luma.gallery.edit.Pt
import app.luma.gallery.edit.Render
import app.luma.gallery.edit.Stroke
import app.luma.gallery.edit.TextItem
import app.luma.gallery.edit.TextTemplate
import app.luma.gallery.edit.Tool
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** «Desenfoque»: a tap chooses the focus, or the finger paints the subject in or out. */
enum class BlurMode { FOCUS, PAINT, UNPAINT }

/**
 * The one owner of the editor. Each section works on a draft over the current [picture]; ✓ paints it in (a new picture,
 * kept for «Deshacer»), ✕ throws it away. The original photo is never touched: «Guardar» makes a copy unless the
 * person chose to replace it (Android asks).
 */
class EditorState(private val scope: CoroutineScope, private val work: kotlinx.coroutines.CoroutineDispatcher = Dispatchers.Default) {
    var picture by mutableStateOf<Bitmap?>(null); private set
    /** The photo as it was opened («Comparar» shows it, «Restaurar» goes back to it). */
    var original by mutableStateOf<Bitmap?>(null); private set
    /** Earlier pictures, for «Deshacer» (the last few). */
    var history by mutableStateOf(emptyList<Bitmap>()); private set
    var tool by mutableStateOf<Tool?>(null); private set
    var busy by mutableStateOf(false); private set
    /** True while «Comparar» is held: the screen shows [original]. */
    var comparing by mutableStateOf(false)
    /** A worked-out preview of the open section (Ajustes' pixel sliders, Desenfoque) on a smaller copy; null = none. */
    var preview by mutableStateOf<Bitmap?>(null); private set
    private var mark = 0

    // «Dibujar», «Mosaico», «Quitar objetos» and the subject of «Desenfoque»
    var strokes by mutableStateOf(emptyList<Stroke>()); private set
    var brush by mutableStateOf(Brush.PEN)
    var color by mutableIntStateOf(EditRules.START_COLOR)
    var size by mutableIntStateOf(EditRules.START_SIZE)
    var mosaicStyle by mutableStateOf(MosaicStyle.PIXEL)
    /** «Mosaico» and «Quitar objetos»: the finger takes marks away instead of painting. */
    var erasing by mutableStateOf(false)
    /** «Quitar objetos»: draw around the object instead of painting over it. */
    var lassoMode by mutableStateOf(false)
    var lassos by mutableStateOf(emptyList<List<Pt>>()); private set
    // «Ajustes» and «Filtros»
    var adjust by mutableStateOf(Adjust()); private set
    var adjustKind by mutableStateOf(AdjustKind.AUTO)
    var filter by mutableStateOf(Filter.NONE)
    var strength by mutableFloatStateOf(1f)
    // «Recortar»
    var frame by mutableStateOf(Box.FULL); private set
    var aspect by mutableStateOf(Aspect.FREE); private set
    var straighten by mutableFloatStateOf(0f); private set
    // «Desenfoque»
    var fNumber by mutableFloatStateOf(Bokeh.START_F); private set
    var blurMode by mutableStateOf(BlurMode.FOCUS)
    /** Faces found by Android in the picture, in fractions of it (x, y; eyes of the width). */
    var faces by mutableStateOf(emptyList<Face>()); private set
    var focus by mutableStateOf<Pt?>(null); private set
    // «Marca de agua»: what it says and where; [takenAt] is when the photo was taken, [place] where (coordinates).
    var watermark by mutableStateOf(app.luma.gallery.edit.Mark())
    var takenAt = 0L; private set
    var place by mutableStateOf<String?>(null)
    // «Texto»
    var texts by mutableStateOf(emptyList<TextItem>()); private set
    var moving by mutableStateOf<Int?>(null); private set
    var textStyle by mutableStateOf(TextItem("", 0, 0f, Pt(0f, 0f)))

    val changed get() = history.isNotEmpty()
    /** The colours of «Ajustes» + «Filtros» while they are being chosen (null = none). */
    val previewMatrix: FloatArray? get() = when (tool) {
        Tool.ADJUST -> ColorMath.adjust(adjust); Tool.FILTERS -> ColorMath.filter(filter, strength); else -> null
    }

    fun start(first: Bitmap, taken: Long = 0L) { picture = first; original = first; history = emptyList(); tool = null; takenAt = taken }

    /** The watermark's words for this photo (null: nothing to write yet). */
    val markWords: String? get() = app.luma.gallery.edit.Watermarks.words(watermark, takenAt, place = place)

    fun open(next: Tool) {
        tool = next; mark = history.size; preview = null
        strokes = emptyList(); texts = emptyList(); lassos = emptyList(); adjust = Adjust(); filter = Filter.NONE; strength = 1f
        frame = Box.FULL; aspect = Aspect.FREE; straighten = 0f; erasing = false; lassoMode = false
        if (next == Tool.MOSAIC || next == Tool.ERASE) size = EditRules.START_SIZE
        if (next == Tool.DRAW && brush == Brush.ERASER) brush = Brush.PEN
        if (next == Tool.BLUR) { fNumber = Bokeh.START_F; focus = null; blurMode = BlurMode.FOCUS; findFaces() }
    }

    /** ✕: back to the picture as it was when the section opened. */
    fun cancel() {
        if (history.size > mark) { picture = history[mark]; history = history.take(mark) }
        tool = null; preview = null
    }

    /** ✓: paints the draft into the picture. */
    fun apply() {
        val base = picture ?: return
        val drawn = strokes; val words = texts; val box = frame; val a = adjust; val f = filter; val s = strength; val angle = straighten
        when (tool) {
            Tool.DRAW -> if (drawn.isNotEmpty()) change { Render.on(base) { c, w, h -> Render.strokes(c, drawn, w, h) } }
            Tool.MOSAIC -> if (drawn.any { it.brush != Brush.ERASER }) change { Render.on(base) { c, w, h -> Render.mosaic(c, base, drawn, w, h) } }
            Tool.TEXT -> if (words.isNotEmpty()) change { Render.on(base) { c, w, h -> Render.texts(c, words, w, h) } }
            Tool.ADJUST, Tool.FILTERS -> if (!a.untouched || (f != Filter.NONE && s > 0f)) change { Render.adjust(base, a, f, s) }
            Tool.CROP -> if (box != Box.FULL || angle != 0f) change { Render.crop(Render.straighten(base, angle), box, 0, false) }
            Tool.WATERMARK -> markWords?.let { words -> val m = watermark; change { Render.on(base) { c, w, h -> Render.watermark(c, m, words, w, h) } } }
            Tool.ERASE -> { val l = lassos; if (drawn.isNotEmpty() || l.isNotEmpty()) change { Render.fill(base, drawn, l) } }
            Tool.BLUR -> { val fn = fNumber; val fc = focus; val fs = faces
                change { Render.bokeh(base, fn, fs.map { it.inPixels(base) }, fc, drawn.filter { it.color == ADD }, drawn.filter { it.color != ADD }) } }
            Tool.STUDIO, null -> Unit
        }
        tool = null; preview = null
    }

    fun undo() { history.lastOrNull()?.let { picture = it; history = history.dropLast(1); mark = mark.coerceAtMost(history.size) } }

    /** «Restaurar»: back to the photo as it was opened (a step that «Deshacer» can take back). */
    fun restoreOriginal() { val o = original ?: return; if (picture !== o) change { o } }

    // Retoque and the buttons of «Recortar» change the picture at once (✕ still takes them back).
    fun enhance() = change { Render.enhance(it) }
    fun sharpen() = change { Render.sharpen(it) }
    fun turn() = change { Render.crop(it, Box.FULL, 1, false) }.also { frame = Box.FULL; aspect = Aspect.FREE }
    fun mirror() = change { Render.crop(it, Box.FULL, 0, true) }
    /** «HD ×2»: twice the pixels, smoothly, with a touch of sharpness. */
    fun upscale() = change { Render.upscale(it) }
    /** «Ampliar»: a bigger canvas of the chosen shape (free: 10 % more each side), borders mirrored. */
    fun expand() { val p = picture ?: return; val r = aspect.ratioFor(p.width, p.height).takeIf { aspect != Aspect.FREE }; change { Render.expand(it, r) }.also { frame = Box.FULL } }
    private var ideas: List<app.luma.gallery.edit.CropIdea> = emptyList()
    private var idea = 0
    /** «Encuadre»: the frame jumps to the best crop by the rule of thirds; tapping again shows the next one. */
    fun suggestFrame() {
        val p = picture ?: return
        if (ideas.isEmpty() || idea >= ideas.size) { ideas = Render.suggestCrops(p, aspect.ratioFor(p.width, p.height)); idea = 0 }
        ideas.getOrNull(idea)?.let { frame = it.box; idea++ }
    }

    fun chooseAspect(next: Aspect) { aspect = next; ideas = emptyList(); picture?.let { frame = EditRules.frame(next, it.width, it.height) } }
    fun dragCorner(corner: Int, p: Pt) {
        val pic = picture ?: return
        frame = aspect.ratioFor(pic.width, pic.height)?.let { EditRules.dragCornerLocked(frame, corner, p, it, pic.width, pic.height) }
            ?: EditRules.dragCorner(frame, corner, p)
    }
    fun moveFrame(dx: Float, dy: Float) { frame = EditRules.moveFrame(frame, dx, dy) }
    fun straightenTo(degrees: Float) { straighten = degrees.coerceIn(-EditRules.MAX_STRAIGHTEN, EditRules.MAX_STRAIGHTEN) }

    fun setAdjust(value: Float) {
        val before = adjust
        adjust = ColorMath.set(adjust, adjustKind, value)
        // Only the sliders that need the pixels are worked out again; the colour matrix is drawn on the fly.
        if (pixelPart(adjust) != pixelPart(before)) refreshPreview()
    }

    private fun pixelPart(a: Adjust) = a.copy(brightness = 0f, contrast = 0f, saturation = 0f, warmth = 0f, tint = 0f)

    fun setF(f: Float) { fNumber = f.coerceIn(1f, 16f); refreshPreview() }

    /** A finger went down at [p] on the picture. */
    fun down(p: Pt) {
        when (tool) {
            Tool.DRAW -> strokes = strokes + Stroke(brush, EditRules.COLORS[color], EditRules.SIZES[size], listOf(p))
            Tool.MOSAIC -> strokes = strokes + Stroke(if (erasing) Brush.ERASER else Brush.PEN, EditRules.COLORS[color], EditRules.SIZES[size], listOf(p), mosaicStyle)
            Tool.ERASE -> if (lassoMode) lassos = lassos + listOf(listOf(p))
                else strokes = strokes + Stroke(if (erasing) Brush.ERASER else Brush.PEN, 0x99FF3B30, EditRules.SIZES[size] * 3, listOf(p))
            Tool.BLUR -> when (blurMode) {
                BlurMode.FOCUS -> { focus = p; refreshPreview() }
                else -> strokes = strokes + Stroke(Brush.PEN, if (blurMode == BlurMode.PAINT) ADD else REMOVE, EditRules.SIZES[size] * 4, listOf(p))
            }
            Tool.TEXT -> moving = texts.indices.minByOrNull { dist(texts[it].at, p) }?.takeIf { dist(texts[it].at, p) < 0.12f }
            else -> Unit
        }
    }

    fun drag(p: Pt) {
        val last = strokes.lastOrNull()
        when {
            tool == Tool.TEXT -> moving?.let { i -> texts = texts.toMutableList().also { it[i] = it[i].copy(at = p) } }
            tool == Tool.ERASE && lassoMode -> lassos.lastOrNull()?.let { l -> lassos = lassos.dropLast(1) + listOf(EditRules.addPoint(l, p)) }
            tool == Tool.BLUR && blurMode == BlurMode.FOCUS -> focus = p
            last == null || (tool != Tool.DRAW && tool != Tool.MOSAIC && tool != Tool.ERASE && tool != Tool.BLUR) -> Unit
            last.brush == Brush.ERASER -> {
                val path = EditRules.addPoint(last.points, p)
                strokes = EditRules.erase(strokes.dropLast(1), path, last.size * 2) + last.copy(points = path)
            }
            else -> strokes = strokes.dropLast(1) + last.copy(points = if (last.brush.shape) EditRules.dragShape(last.points, p) else EditRules.addPoint(last.points, p))
        }
    }

    fun up() {
        moving = null; strokes = strokes.filterNot { it.brush == Brush.ERASER }
        lassos = lassos.filter { it.size >= 3 }
        if (tool == Tool.BLUR) refreshPreview()
    }

    /** «Deshacer» inside a section: the last mark, outline or text. */
    fun undoDraft() {
        when {
            tool == Tool.TEXT -> texts = texts.dropLast(1)
            tool == Tool.ERASE && lassoMode && lassos.isNotEmpty() -> lassos = lassos.dropLast(1)
            else -> { strokes = strokes.dropLast(1); if (tool == Tool.BLUR) refreshPreview() }
        }
    }

    fun addText(text: String) {
        val clean = EditRules.cleanText(text) ?: return
        val s = textStyle
        texts = texts + TextItem(clean, EditRules.COLORS[color], TEXT_SIZES[size], Pt(0.5f, 0.5f), s.bold, s.italic, s.shadow, s.template)
    }

    /** Bold, italic, shadow or template: for the next texts and the last one added. */
    fun styleText(bold: Boolean = textStyle.bold, italic: Boolean = textStyle.italic, shadow: Boolean = textStyle.shadow, template: TextTemplate = textStyle.template) {
        textStyle = textStyle.copy(bold = bold, italic = italic, shadow = shadow, template = template)
        texts.lastOrNull()?.let { t -> texts = texts.dropLast(1) + t.copy(bold = bold, italic = italic, shadow = shadow, template = template) }
    }

    /** Works the open section's preview out again on a smaller copy (only one at a time; the last wins). */
    private fun refreshPreview() {
        val base = picture ?: return
        val open = tool
        val a = adjust; val fn = fNumber; val fc = focus; val fs = faces; val drawn = strokes
        previewJob?.cancel()
        previewJob = scope.launch {
            val next = withContext(work) {
                val small = small(base)
                when (open) {
                    Tool.ADJUST -> if (a.needsPixels) Render.tone(small, a) else null
                    Tool.BLUR -> Render.bokeh(small, fn, fs.map { it.inPixels(small) }, fc, drawn.filter { it.color == ADD }, drawn.filter { it.color != ADD })
                    else -> null
                }
            }
            if (tool == open) preview = next
        }
    }
    private var previewJob: Job? = null

    /** Faces in the picture (Android's own detector), then the first preview. */
    private fun findFaces() {
        val base = picture ?: return
        scope.launch {
            val found = withContext(work) { val s = small(base); Render.faces(s).map { Face(it.x / s.width, it.y / s.height, it.eyes / s.width) } }
            faces = found
            refreshPreview()
        }
    }

    private fun small(p: Bitmap): Bitmap {
        val k = PREVIEW_SIDE.toFloat() / maxOf(p.width, p.height)
        return if (k >= 1f) p else p.scale((p.width * k).toInt().coerceAtLeast(1), (p.height * k).toInt().coerceAtLeast(1))
    }

    private fun Face.inPixels(b: Bitmap) = Face(x * b.width, y * b.height, eyes * b.width)

    private fun change(make: (Bitmap) -> Bitmap) {
        val base = picture ?: return
        if (busy) return
        busy = true
        scope.launch {
            try {
                val next = withContext(work) { make(base) }
                history = (history + base).takeLast(KEEP); mark = mark.coerceAtMost(history.size)
                picture = next
            } finally { busy = false }
        }
    }

    private fun dist(a: Pt, b: Pt) = kotlin.math.hypot(a.x - b.x, a.y - b.y)

    companion object {
        const val KEEP = 8
        const val PREVIEW_SIDE = 1080
        /** The subject painted in (green) and out (red) in «Desenfoque». */
        const val ADD = 0x8834C759L
        const val REMOVE = 0x88FF3B30L
        val TEXT_SIZES = listOf(0.04f, 0.06f, 0.08f, 0.11f, 0.15f)
    }
}
