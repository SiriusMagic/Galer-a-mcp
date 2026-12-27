package app.luma.gallery.index

import app.luma.gallery.data.Library
import app.luma.gallery.data.Media
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * «Buscar con una frase» on the phone, without a model: a sentence like «videos de marzo de 2024 en WhatsApp» or
 * «favoritas del verano pasado» is read word by word into filters (dates, type, favorites, screenshots) and the
 * words left are looked for in the name or the album; [Query.look] is the same phrase without the filters, for the add-on that
 * searches by what is seen. Spanish and English. Pure, tested.
 */
object Phrase {
    enum class Type { ANY, PHOTO, VIDEO }

    data class Query(
        val words: List<String> = emptyList(),
        val from: LocalDate? = null, val to: LocalDate? = null,
        val type: Type = Type.ANY, val favorites: Boolean = false, val screenshots: Boolean = false,
        /** What was understood, in the words of the phrase (shown to the AI and on screen). */
        val understood: List<String> = emptyList(),
        /** What the photo should show, as written («perro en la playa»); empty when the phrase only says when or which kind. */
        val look: String = "",
    ) {
        val filters get() = from != null || type != Type.ANY || favorites || screenshots
    }

    private val MONTHS = listOf(
        listOf("enero", "january", "jan", "ene"), listOf("febrero", "february", "feb"), listOf("marzo", "march", "mar"),
        listOf("abril", "april", "abr", "apr"), listOf("mayo", "may"), listOf("junio", "june", "jun"), listOf("julio", "july", "jul"),
        listOf("agosto", "august", "ago", "aug"), listOf("septiembre", "setiembre", "september", "sep", "sept"),
        listOf("octubre", "october", "oct"), listOf("noviembre", "november", "nov"), listOf("diciembre", "december", "dic", "dec"))
    /** Seasons of the northern hemisphere, by month (summer = June–August). */
    private val SEASONS = mapOf("primavera" to 3, "spring" to 3, "verano" to 6, "summer" to 6, "otono" to 9, "autumn" to 9, "fall" to 9,
        "invierno" to 12, "winter" to 12)
    private val PHOTO = setOf("foto", "fotos", "imagen", "imagenes", "photo", "photos", "picture", "pictures", "image", "images")
    private val VIDEO = setOf("video", "videos", "clip", "clips", "pelicula")
    private val FAVS = setOf("favorita", "favoritas", "favorito", "favoritos", "favorite", "favorites", "favourite", "favourites")
    private val SHOTS = setOf("captura", "capturas", "pantallazo", "pantallazos", "screenshot", "screenshots")
    private val STOP = setOf("de", "del", "la", "el", "los", "las", "en", "con", "un", "una", "y", "mi", "mis", "que", "por", "para",
        "al", "a", "the", "of", "in", "on", "from", "my", "and", "with", "at", "during", "durante", "tomadas", "taken", "hechas")

    fun parse(text: String, today: LocalDate = LocalDate.now()): Query {
        val said0 = text.lowercase().split(Regex("[^\\p{L}\\p{M}\\p{N}]+")).filter { it.isNotEmpty() }
        val tokens = said0.map { ContentSearch.fold(it).filter { c -> c in 'a'..'z' || c in '0'..'9' } }
        val look = ArrayList<Pair<String, Boolean>>() // the word, and whether it means something by itself
        var q = Query()
        var month: Int? = null; var year: Int? = null; var season: Int? = null
        var i = 0
        fun next(vararg w: String) = tokens.getOrNull(i + 1) in w
        while (i < tokens.size) {
            val t = tokens[i]
            val said = q.understood
            when {
                t in PHOTO -> q = q.copy(type = Type.PHOTO, understood = said + t)
                t in VIDEO -> q = q.copy(type = Type.VIDEO, understood = said + t)
                t in FAVS -> q = q.copy(favorites = true, understood = said + t)
                t in SHOTS -> q = q.copy(screenshots = true, understood = said + t)
                t == "hoy" || t == "today" -> q = q.copy(from = today, to = today, understood = said + t)
                t == "ayer" || t == "yesterday" -> q = q.copy(from = today.minusDays(1), to = today.minusDays(1), understood = said + t)
                (t == "esta" || t == "this") && next("semana", "week") -> {
                    val monday = today.with(DayOfWeek.MONDAY); q = q.copy(from = monday, to = today, understood = said + "$t ${tokens[i + 1]}"); i++
                }
                (t == "este" || t == "this") && next("mes", "month") -> { q = q.copy(from = today.withDayOfMonth(1), to = today, understood = said + "$t ${tokens[i + 1]}"); i++ }
                (t == "este" || t == "this") && next("ano", "year") -> { year = today.year; q = q.copy(understood = said + "$t ${tokens[i + 1]}"); i++ }
                t == "last" && next("year") -> { year = today.year - 1; q = q.copy(understood = said + "last year"); i++ }
                (t == "mes" && next("pasado")) || (t == "last" && next("month")) -> {
                    val start = today.withDayOfMonth(1).minusMonths(1)
                    q = q.copy(from = start, to = start.plusMonths(1).minusDays(1), understood = said + "$t ${tokens[i + 1]}"); i++
                }
                t == "ano" && next("pasado") -> { year = today.year - 1; q = q.copy(understood = said + "ano pasado"); i++ }
                t == "ano" || t == "year" -> Unit
                isYear(t) -> { year = t.toInt(); q = q.copy(understood = said + t) }
                // «mar» is the sea, unless a year follows («mar 2024»).
                MONTHS.indexOfFirst { t in it }.let { it >= 0 && (t.length > 3 || t in setOf("may", "jun", "jul") || t == "mar" && (isYear(tokens.getOrNull(i + 1)) || next("de") && isYear(tokens.getOrNull(i + 2)))) } -> {
                    month = MONTHS.indexOfFirst { t in it } + 1; q = q.copy(understood = said + t)
                }
                t in SEASONS -> {
                    season = SEASONS[t]; q = q.copy(understood = said + t)
                    if (next("pasado", "pasada")) { year = today.year - 1; i++ }
                }
                t in STOP -> look += said0[i] to false
                else -> { look += said0[i] to true; if (t.length >= 2) q = q.copy(words = q.words + t) }
            }
            i++
        }
        q = q.copy(look = look.dropWhile { !it.second }.dropLastWhile { !it.second }.joinToString(" ") { it.first })
        val y = year; val s = season; val m = month
        return when {
            q.from != null -> q
            s != null -> {
                val start = LocalDate.of(y ?: seasonYear(s, today), s, 1)
                q.copy(from = start, to = start.plusMonths(3).minusDays(1))
            }
            m != null -> {
                val start = LocalDate.of(y ?: if (m > today.monthValue) today.year - 1 else today.year, m, 1)
                q.copy(from = start, to = start.plusMonths(1).minusDays(1))
            }
            y != null -> q.copy(from = LocalDate.of(y, 1, 1), to = LocalDate.of(y, 12, 31))
            else -> q
        }
    }

    private fun isYear(t: String?) = t?.length == 4 && t.toIntOrNull()?.let { it in 1900..2100 } == true

    /** The latest season of that kind that has already started. */
    private fun seasonYear(startMonth: Int, today: LocalDate) = if (startMonth > today.monthValue) today.year - 1 else today.year

    /** Dates, type, favourites and screenshots, without looking at the words. */
    fun fits(q: Query, m: Media, favorites: Set<String>, zone: ZoneId = ZoneId.systemDefault()): Boolean {
        if (q.type == Type.PHOTO && m.isVideo || q.type == Type.VIDEO && !m.isVideo) return false
        if (q.favorites && m.key !in favorites) return false
        if (q.screenshots && !Library.isScreenshot(m)) return false
        if (q.from != null) {
            val d = Instant.ofEpochMilli(m.takenAt).atZone(zone).toLocalDate()
            if (d.isBefore(q.from) || d.isAfter(q.to ?: q.from)) return false
        }
        return true
    }

    fun matches(q: Query, m: Media, favorites: Set<String>, zone: ZoneId = ZoneId.systemDefault()): Boolean {
        if (!fits(q, m, favorites, zone)) return false
        val text = ContentSearch.fold("${m.name} ${m.folder}")
        return q.words.all { it in text }
    }

    /** Newest first. Nothing when the phrase says nothing usable. */
    fun search(text: String, media: List<Media>, favorites: Set<String>, today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()): List<Media> {
        val q = parse(text, today)
        if (!q.filters && q.words.isEmpty()) return emptyList()
        return media.filter { matches(q, it, favorites, zone) }.sortedByDescending { it.takenAt }
    }
}
