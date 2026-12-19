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
                else -> throw IllegalArgumentException("Unknown op '$op' (filter, adjust, rotate, flip, crop, watermark, enhance, sharpen).")
            }
        }
    }

    /** Filter names as the tools show them: lowercase enum names («mono», «amber»…). */
    fun filter(name: String): Filter = Filter.entries.firstOrNull { it.name.equals(name.trim(), true) }
        ?: throw IllegalArgumentException("Unknown filter '$name'. Use gallery_filters to list them.")

    private fun level(o: JSONObject, key: String): Float = o.optDouble(key, 0.0).toFloat().also {
        require(it in -1f..1f) { "$key is -1..1." }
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
