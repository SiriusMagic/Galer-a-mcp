package app.luma.gallery.edit

import org.json.JSONArray
import org.json.JSONObject

/** One step of an edit asked without the screen (MCP `gallery_edit_apply`), in order. */
sealed class EditOp {
    /** A filter at [strength] (0..1) and «Ajustes» (all sliders, auto included). */
    data class Colors(val filter: Filter = Filter.NONE, val adjust: Adjust = Adjust(), val strength: Float = 1f) : EditOp()
    /** «Enderezar» by [degrees] (-45..45), grown so no corner is empty. */
    data class Straighten(val degrees: Float) : EditOp()
    data class Turn(val quarterTurns: Int, val flip: Boolean = false) : EditOp()
    data class Crop(val box: Box) : EditOp()
    data class Watermark(val mark: Mark) : EditOp()
    data object Enhance : EditOp()
    data object Sharpen : EditOp()
    /** «Quitar objetos» on these boxes and polygons (fractions of the photo), rebuilt by [Inpaint]. */
    data class Erase(val boxes: List<Box>, val polygons: List<List<Pt>> = emptyList()) : EditOp()
    /** «Desenfoque de retrato» at f-number [f]; the subject is the faces found, else an oval at [focus] (default the middle). */
    data class Blur(val f: Float, val focus: Pt?) : EditOp()
    /** «Mosaico» over [boxes] in [style] ([color] for the patterns). */
    data class Mosaic(val boxes: List<Box>, val style: MosaicStyle, val color: Long) : EditOp()
    /** «Texto». */
    data class Text(val item: TextItem) : EditOp()
    data object Upscale : EditOp()
    /** «Ampliar» to width / height [ratio] (null: 10 % more each side). */
    data class Expand(val ratio: Float?) : EditOp()
}

/** Reads and checks the steps (pure, tested). Any mistake is an [IllegalArgumentException] whose message says what. */
object EditOps {
    const val MAX = 12
    const val NAMES = "filter, adjust, auto_adjust, rotate, flip, straighten, crop, watermark, enhance, sharpen, erase_mask, " +
        "blur_background, mosaic, text, upscale, expand"

    /** Every «Ajustes» key with its range (lowest, 1), for the tools. */
    fun adjustRanges(): Map<String, Float> = AdjustKind.entries.associate { it.key to it.min }

    private fun adjust(o: JSONObject): Adjust {
        val known = AdjustKind.entries.map { it.key }.toSet()
        val keys = o.keys().asSequence().filter { it != "op" }.toList()
        keys.firstOrNull { it !in known }?.let { throw IllegalArgumentException("Unknown adjust '$it' (${known.joinToString()}).") }
        return AdjustKind.entries.fold(Adjust()) { a, k ->
            if (!o.has(k.key)) a else {
                val v = o.optDouble(k.key, Double.NaN).toFloat()
                require(!v.isNaN() && v in k.min..1f) { "${k.key} is ${if (k.min < 0) "-1" else "0"}..1." }
                ColorMath.set(a, k, v)
            }
        }
    }

    private fun unit(o: JSONObject, key: String, default: Float): Float = o.optDouble(key, default.toDouble()).toFloat().also {
        require(it in 0f..1f) { "$key is 0..1." }
    }

    private fun fNumber(o: JSONObject): Float = o.optDouble("f_number", Bokeh.START_F.toDouble()).toFloat().also {
        require(it in 1f..16f) { "f_number is 1..16 (lower = more blur)." }
    }

    private fun point(o: JSONObject): Pt? {
        if (!o.has("x") && !o.has("y")) return null
        val x = o.optDouble("x", -1.0).toFloat(); val y = o.optDouble("y", -1.0).toFloat()
        require(x in 0f..1f && y in 0f..1f) { "x and y are fractions 0..1." }
        return Pt(x, y)
    }

    fun mosaicStyle(name: String): MosaicStyle = MosaicStyle.entries.firstOrNull { it.key.equals(name.trim(), true) }
        ?: throw IllegalArgumentException("style is ${MosaicStyle.entries.joinToString { it.key }}.")

    /** «#RRGGBB» as 0xFFRRGGBB. */
    private fun color(o: JSONObject, default: Long): Long {
        val t = o.optString("color").trim()
        if (t.isEmpty()) return default
        require(Regex("#?[0-9a-fA-F]{6}").matches(t)) { "color is #RRGGBB." }
        return 0xFF000000 or t.removePrefix("#").toLong(16)
    }

    private fun text(o: JSONObject): TextItem {
        val words = EditRules.cleanText(o.optString("text")) ?: throw IllegalArgumentException("text needs text.")
        val at = point(o) ?: Pt(0.5f, 0.5f)
        val size = o.optDouble("size", 0.08).toFloat().also { require(it in 0.02f..0.3f) { "size is 0.02..0.3 of the shorter side." } }
        val template = o.optString("template", "plain").let { n -> TextTemplate.entries.firstOrNull { it.key.equals(n.trim(), true) }
            ?: throw IllegalArgumentException("template is ${TextTemplate.entries.joinToString { it.key }}.") }
        return TextItem(words, color(o, 0xFFFFFFFF), size, at, o.optBoolean("bold", true), o.optBoolean("italic", false), o.optBoolean("shadow", true), template)
    }

    private fun erase(o: JSONObject): EditOp.Erase {
        val boxes = if (o.has("boxes")) boxes(o, "erase_mask", 0.25f) else emptyList()
        val polygons = o.optJSONArray("polygons")?.let { list ->
            require(list.length() in 1..10) { "polygons: 1 to 10, each a list of 3..64 points {x,y} (0..1)." }
            (0 until list.length()).map { i ->
                val pts = list.optJSONArray(i) ?: throw IllegalArgumentException("Polygon ${i + 1} is not a list.")
                require(pts.length() in 3..64) { "each polygon has 3..64 points." }
                (0 until pts.length()).map { k -> point(pts.optJSONObject(k) ?: JSONObject()) ?: throw IllegalArgumentException("Points are {x,y}.") }
            }
        }.orEmpty()
        require(boxes.isNotEmpty() || polygons.isNotEmpty()) { "erase_mask needs boxes and/or polygons." }
        polygons.forEach { require(Masks.coverage(Masks.polygon(it, 64, 64)) <= 0.25f) { "each polygon may cover at most a quarter of the photo." } }
        return EditOp.Erase(boxes, polygons)
    }

    fun parse(ops: JSONArray?): List<EditOp> {
        require(ops != null && ops.length() > 0) { "ops must list at least one step." }
        require(ops.length() <= MAX) { "At most $MAX steps." }
        return (0 until ops.length()).map { i ->
            val o = ops.optJSONObject(i) ?: throw IllegalArgumentException("Step ${i + 1} is not an object.")
            when (val op = o.optString("op")) {
                "filter" -> EditOp.Colors(filter = filter(o.optString("name")), strength = unit(o, "strength", 1f))
                "adjust" -> EditOp.Colors(adjust = adjust(o))
                "auto_adjust" -> EditOp.Colors(adjust = Adjust(auto = unit(o, "strength", 1f)))
                "straighten" -> EditOp.Straighten(o.optDouble("degrees", Double.NaN).toFloat().also {
                    require(!it.isNaN() && it in -EditRules.MAX_STRAIGHTEN..EditRules.MAX_STRAIGHTEN) { "straighten needs degrees -45..45." } })
                "blur_background" -> EditOp.Blur(fNumber(o), point(o))
                "mosaic" -> EditOp.Mosaic(boxes(o, "mosaic", 1f), mosaicStyle(o.optString("style", "pixel")), color(o, 0xFFFFFFFF))
                "text" -> EditOp.Text(text(o))
                "rotate" -> EditOp.Turn(o.optInt("turns", 1).also { require(it in -3..3) { "turns is -3..3 (quarter turns clockwise)." } })
                "flip" -> EditOp.Turn(0, true)
                "crop" -> EditOp.Crop(box(o))
                "watermark" -> EditOp.Watermark(mark(o))
                "enhance" -> EditOp.Enhance
                "sharpen" -> EditOp.Sharpen
                "erase_mask" -> erase(o)
                "upscale" -> EditOp.Upscale
                "expand" -> EditOp.Expand(ratio(o.optString("ratio", "more")))
                else -> throw IllegalArgumentException("Unknown op '$op' ($NAMES).")
            }
        }
    }

    /** Filter names as the tools show them: lowercase enum names («mono», «amber»…). */
    fun filter(name: String): Filter = Filter.entries.firstOrNull { it.name.equals(name.trim(), true) }
        ?: throw IllegalArgumentException("Unknown filter '$name'. Use gallery_filters to list them.")

    private fun level(o: JSONObject, key: String): Float = o.optDouble(key, 0.0).toFloat().also {
        require(it in -1f..1f) { "$key is -1..1." }
    }

    /** «1:1», «4:5», «16:9»… as width / height; «more» is null (10 % on each side). */
    fun ratio(text: String): Float? {
        if (text.trim().equals("more", true)) return null
        val parts = text.trim().split(':').mapNotNull { it.trim().toIntOrNull() }
        require(parts.size == 2 && parts.all { it in 1..32 }) { "ratio is like 1:1, 4:5, 9:16, 16:9, or more." }
        return parts[0].toFloat() / parts[1]
    }

    private fun boxes(o: JSONObject, op: String, maxArea: Float): List<Box> {
        val list = o.optJSONArray("boxes")
        require(list != null && list.length() in 1..10) { "$op needs boxes: 1 to 10 objects {left,top,right,bottom} (0..1)." }
        return (0 until list.length()).map { i ->
            val b = list.optJSONObject(i) ?: throw IllegalArgumentException("Box ${i + 1} is not an object.")
            Box(b.optDouble("left", -1.0).toFloat(), b.optDouble("top", -1.0).toFloat(), b.optDouble("right", -1.0).toFloat(), b.optDouble("bottom", -1.0).toFloat())
                .also { require(it.left in 0f..1f && it.top in 0f..1f && it.right in 0f..1f && it.bottom in 0f..1f && it.width > 0f && it.height > 0f) { "box edges are fractions 0..1, right > left, bottom > top." }
                    require(it.width * it.height <= maxArea) { "each box may cover at most ${if (maxArea < 1f) "a quarter" else "all"} of the photo." } }
        }
    }

    private fun box(o: JSONObject): Box {
        val b = Box(o.optDouble("left", 0.0).toFloat(), o.optDouble("top", 0.0).toFloat(), o.optDouble("right", 1.0).toFloat(), o.optDouble("bottom", 1.0).toFloat())
        require(b.left in 0f..1f && b.top in 0f..1f && b.right in 0f..1f && b.bottom in 0f..1f) { "crop edges are fractions 0..1." }
        require(b.width >= 0.05f && b.height >= 0.05f) { "crop must keep at least 5 % of each side." }
        return b
    }

    private fun mark(o: JSONObject): Mark {
        val content = runCatching { MarkContent.valueOf(o.optString("content", "stamp").uppercase()) }
            .getOrElse { throw IllegalArgumentException("content is stamp, date or custom.") }
        val place = runCatching { MarkPlace.valueOf(o.optString("place", "bottom_right").uppercase()) }
            .getOrElse { throw IllegalArgumentException("place is bottom_right, bottom_left, bottom_center, top_right or top_left.") }
        val text = o.optString("text")
        require(content != MarkContent.CUSTOM || EditRules.cleanText(text) != null) { "custom watermark needs text." }
        return Mark(content, place, text.take(60), withPlace = o.optBoolean("with_place", false))
    }
}
