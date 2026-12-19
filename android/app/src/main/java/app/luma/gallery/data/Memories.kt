package app.luma.gallery.data

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * A collection Luma builds by itself for the Memorias tab. [month] is the month for MONTH, the first month of the
 * season for SEASON (3, 6, 9 or 12) and the month of the Saturday for WEEKEND (whose day is [day]).
 */
data class Memory(val id: String, val kind: Kind, val items: List<Media>, val year: Int = 0, val month: Int = 0, val day: Int = 0) {
    enum class Kind { ON_THIS_DAY, MONTH, SEASON, WEEKEND }
    val cover get() = items.first()
}

/**
 * Pure rules (tested): «Un día como hoy», the last months with many photos, the seasons (northern hemisphere:
 * spring from March) with many photos and the recent weekends with several.
 */
object Memories {
    const val SEASON_MIN = 12
    const val WEEKEND_MIN = 5

    fun build(media: List<Media>, today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()): List<Memory> {
        fun date(m: Media) = Instant.ofEpochMilli(m.takenAt).atZone(zone).toLocalDate()
        fun newest(items: List<Media>) = items.sortedByDescending { it.takenAt }
        val result = ArrayList<Memory>()
        // Same day (± 3) in earlier years, one memory per year.
        media.filter { val d = date(it); d.year < today.year && kotlin.math.abs(d.withYear(today.year).toEpochDay() - today.toEpochDay()) <= 3 }
            .groupBy { date(it).year }.toSortedMap(compareByDescending { it })
            .forEach { (year, items) -> result += Memory("day-$year", Memory.Kind.ON_THIS_DAY, newest(items), year = year) }
        // The six most recent months with at least 6 items.
        media.groupBy { date(it).let { d -> d.year * 100 + d.monthValue } }.filterValues { it.size >= 6 }
            .toSortedMap(compareByDescending { it }).entries.take(6)
            .forEach { (key, items) -> result += Memory("month-$key", Memory.Kind.MONTH, newest(items), key / 100, key % 100) }
        // The four most recent seasons that are over, with at least SEASON_MIN items.
        val current = seasonStart(today)
        media.groupBy { seasonStart(date(it)) }.filter { (start, items) -> start.isBefore(current) && items.size >= SEASON_MIN }
            .toSortedMap(compareByDescending { it }).entries.take(4)
            .forEach { (start, items) -> result += Memory("season-$start", Memory.Kind.SEASON, newest(items), start.year, start.monthValue) }
        // The three most recent weekends (Saturday and Sunday, before this one) with at least WEEKEND_MIN items.
        media.filter { date(it).dayOfWeek in setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY) }
            .groupBy { date(it).let { d -> if (d.dayOfWeek == DayOfWeek.SUNDAY) d.minusDays(1) else d } }
            .filter { (saturday, items) -> saturday.isBefore(today.minusDays(1)) && today.toEpochDay() - saturday.toEpochDay() <= 120 && items.size >= WEEKEND_MIN }
            .toSortedMap(compareByDescending { it }).entries.take(3)
            .forEach { (sat, items) -> result += Memory("weekend-$sat", Memory.Kind.WEEKEND, newest(items), sat.year, sat.monthValue, sat.dayOfMonth) }
        return result.filter { it.items.isNotEmpty() }
    }

    /** «Quitar de esta memoria»: [out] holds «memory id/photo key»; a memory left empty goes away. */
    fun without(memories: List<Memory>, out: Set<String>): List<Memory> = if (out.isEmpty()) memories else
        memories.map { m -> m.copy(items = m.items.filterNot { "${m.id}/${it.key}" in out }) }.filter { it.items.isNotEmpty() }

    /** The keys [out] gets when [keys] leave memory [id]. */
    fun remove(out: Set<String>, id: String, keys: Collection<String>): Set<String> = out + keys.map { "$id/$it" }

    /** 1 March, 1 June, 1 September or 1 December (winter belongs to the year it starts in). */
    fun seasonStart(d: LocalDate): LocalDate {
        val m = d.monthValue
        return when {
            m < 3 -> LocalDate.of(d.year - 1, 12, 1)
            else -> LocalDate.of(d.year, listOf(3, 6, 9, 12).last { it <= m }, 1)
        }
    }
}
