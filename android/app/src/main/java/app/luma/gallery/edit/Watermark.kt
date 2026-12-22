package app.luma.gallery.edit

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** «Marca de agua»: what it says. STAMP = date and time the photo was taken; DATE = only the day; CUSTOM = [Mark.text]. */
enum class MarkContent { STAMP, DATE, CUSTOM }

/** Where it goes. */
enum class MarkPlace { BOTTOM_RIGHT, BOTTOM_LEFT, BOTTOM_CENTER, TOP_RIGHT, TOP_LEFT }

/** One watermark; [size] is a fraction of the picture's shorter side; [color] is 0xAARRGGBB. */
data class Mark(val content: MarkContent = MarkContent.STAMP, val place: MarkPlace = MarkPlace.BOTTOM_RIGHT,
    val text: String = "", val size: Float = 0.04f, val color: Long = 0xFFFFFFFF, val opacity: Float = 0.9f,
    /** Adds where the photo was taken (its GPS coordinates; no place names, that would need internet). */
    val withPlace: Boolean = false)

/** Pure rules (tested). */
object Watermarks {
    val SIZES = listOf(0.025f, 0.035f, 0.045f, 0.06f, 0.08f)

    /**
     * The words of [mark] for a photo taken at [takenAt] (ms) at [place] (its coordinates as text, null if unknown);
     * null when there is nothing to write.
     */
    fun words(mark: Mark, takenAt: Long, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault(), place: String? = null): String? {
        val main = mainWords(mark, takenAt, zone, locale)
        val where = place?.takeIf { mark.withPlace && it.isNotBlank() }
        return when {
            main != null && where != null -> "$main · $where"
            else -> main ?: where
        }
    }

    private fun mainWords(mark: Mark, takenAt: Long, zone: ZoneId, locale: Locale): String? {
        val time = Instant.ofEpochMilli(takenAt).atZone(zone)
        return when (mark.content) {
            MarkContent.STAMP -> DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withLocale(locale).format(time)
            MarkContent.DATE -> DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale).format(time)
            MarkContent.CUSTOM -> EditRules.cleanText(mark.text)?.take(60)
        }
    }

    /** Left and baseline of a text [textW] wide whose glyphs go [ascent] up and [descent] down, on a [w]×[h] picture. */
    fun anchor(place: MarkPlace, w: Int, h: Int, textW: Float, ascent: Float, descent: Float): Pair<Float, Float> {
        val margin = minOf(w, h) * 0.035f
        val x = when (place) {
            MarkPlace.BOTTOM_RIGHT, MarkPlace.TOP_RIGHT -> w - margin - textW
            MarkPlace.BOTTOM_LEFT, MarkPlace.TOP_LEFT -> margin
            MarkPlace.BOTTOM_CENTER -> (w - textW) / 2
        }
        val y = if (place == MarkPlace.TOP_LEFT || place == MarkPlace.TOP_RIGHT) margin + ascent else h - margin - descent
        return x to y
    }
}
