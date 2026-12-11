package app.luma.gallery.index

import app.luma.gallery.data.Media
import java.text.Normalizer

/**
 * Search by name or album: every word of the query must appear in the file name or its folder. Nothing is analysed
 * and no picture is read, so it works the same for every photo and video. Newest first.
 */
object ContentSearch {
    data class Hit(val media: Media, val score: Float, val why: List<String>)

    fun search(query: String, media: List<Media>): List<Hit> {
        val words = tokens(query)
        if (words.isEmpty()) return emptyList()
        return media.mapNotNull { item ->
            val text = fold("${item.name} ${item.folder}")
            if (words.all { text.contains(it) }) Hit(item, 1f, words) else null
        }.sortedByDescending { it.media.dateAdded }
    }

    fun tokens(query: String) = fold(query).split(Regex("[^a-z0-9]+")).filter { it.length >= 2 && it !in STOP }

    /** Lowercase without accents (ñ becomes n), so «Cumpleaños», «cumpleanos» and «CUMPLEAÑOS» match. */
    fun fold(text: String): String = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")

    private val STOP = setOf("de", "la", "el", "los", "las", "en", "con", "un", "una", "y", "mi", "mis", "fotos", "foto", "del", "al", "the", "of")
}
