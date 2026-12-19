package app.luma.gallery.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** «Fotos destacadas» for the home-screen widget (pure, tested): one photo a day, the same all day long. */
object Featured {
    /**
     * From «Un día como hoy» if there is one, else the favorites, else every photo; which one depends on the date,
     * so it changes each day and stays put during it. Videos are skipped.
     */
    fun pick(media: List<Media>, favorites: Set<String>, today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()): Media? {
        val photos = media.filterNot { it.isVideo }
        val onThisDay = photos.filter {
            val d = Instant.ofEpochMilli(it.takenAt).atZone(zone).toLocalDate()
            d.year < today.year && d.monthValue == today.monthValue && d.dayOfMonth == today.dayOfMonth
        }
        val pool = onThisDay.ifEmpty { photos.filter { it.key in favorites } }.ifEmpty { photos }.sortedBy { it.key }
        if (pool.isEmpty()) return null
        return pool[Math.floorMod(today.toEpochDay() * 7919, pool.size.toLong()).toInt()]
    }
}
