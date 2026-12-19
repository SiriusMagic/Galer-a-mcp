package app.luma.gallery.edit

import org.json.JSONArray
import org.json.JSONObject

/** One step of an edit asked without the screen (MCP `gallery_edit_apply`), in order. */
sealed class EditOp {
    data class Colors(val filter: Filter = Filter.NONE, val adjust: Adjust = Adjust()) : EditOp()
    data class Turn(val quarterTurns: Int, val flip: Boolean = false) : EditOp()
    data class Crop(val box: Box) : EditOp()
    data class Watermark(val mark: Mark) : EditOp()
    data object Enhance : EditOp()
    data object Sharpen : EditOp()
    /** «Quitar objetos» on these boxes (fractions of the photo). */
    data class Erase(val boxes: List<Box>) : EditOp()
    data object Upscale : EditOp()
    /** «Ampliar» to width / height [ratio] (null: 10 % more each side). */
    data class Expand(val ratio: Float?) : EditOp()
}

/** Reads and checks the steps (pure, tested). Any mistake is an [IllegalArgumentException] whose message says what. */
object EditOps {
    const val MAX = 12

    fun parse(ops: JSONArray?): List<EditOp> {
        require(ops != null && ops.length() > 0) { "ops must list at least one step." }
        require(ops.length() <= MAX) { "At most $MAX steps." }
        return (0 until ops.length()).map { i ->
            val o = ops.optJSONObject(i) ?: throw IllegalArgumentException("Step ${i + 1} is not an object.")
            when (val op = o.optString("op")) {
                "filter" -> EditOp.Colors(filter = filter(o.optString("name")))
                "adjust" -> EditOp.Colors(adjust = Adjust(level(o, "brightness"), level(o, "contrast"), level(o, "saturation"), level(o, "warmth")))
                "rotate" -> EditOp.Turn(o.optInt("turns", 1).also { require(it in -3..3) { "turns is -3..3 (quarter turns clockwise)." } })
                "flip" -> EditOp.Turn(0, true)
                "crop" -> EditOp.Crop(box(o))
                "watermark" -> EditOp.Watermark(mark(o))
                "enhance" -> EditOp.Enhance
                "sharpen" -> EditOp.Sharpen
                "erase_mask" -> EditOp.Erase(boxes(o))
                "upscale" -> EditOp.Upscale
                "expand" -> EditOp.Expand(ratio(o.optString("ratio", "more")))
                else -> throw IllegalArgumentException("Unknown op '$op' (filter, adjust, rotate, flip, crop, watermark, enhance, sharpen, erase_mask, upscale, expand).")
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

    private fun boxes(o: JSONObject): List<Box> {
        val list = o.optJSONArray("boxes")
        require(list != null && list.length() in 1..10) { "erase_mask needs boxes: 1 to 10 objects {left,top,right,bottom} (0..1)." }
        return (0 until list.length()).map { i ->
            val b = list.optJSONObject(i) ?: throw IllegalArgumentException("Box ${i + 1} is not an object.")
            Box(b.optDouble("left", -1.0).toFloat(), b.optDouble("top", -1.0).toFloat(), b.optDouble("right", -1.0).toFloat(), b.optDouble("bottom", -1.0).toFloat())
                .also { require(it.left in 0f..1f && it.top in 0f..1f && it.right in 0f..1f && it.bottom in 0f..1f && it.width > 0f && it.height > 0f) { "box edges are fractions 0..1, right > left, bottom > top." }
                    require(it.width * it.height <= 0.25f) { "each box may cover at most a quarter of the photo." } }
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
        return Mark(content, place, text.take(60))
    }
}
