package app.luma.gallery.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** What the widget shows: off in Ajustes, no access to the photos yet, no photo, or one photo. */
sealed class WidgetContent {
    data object Off : WidgetContent()
    data object NoAccess : WidgetContent()
    data object Empty : WidgetContent()
    data class Photo(val item: Media) : WidgetContent()
}

/** «Fotos destacadas» for the home-screen widget (pure, tested): one photo a day, the same all day long. */
object Featured {
    /** What the widget shows, given the switch in Ajustes and whether Luma may read the photos. */
    fun content(on: Boolean, granted: Boolean, media: () -> List<Media>, favorites: Set<String>, today: LocalDate = LocalDate.now(),
        zone: ZoneId = ZoneId.systemDefault()): WidgetContent = when {
        !on -> WidgetContent.Off
        !granted -> WidgetContent.NoAccess
        else -> pick(media(), favorites, today, zone)?.let { WidgetContent.Photo(it) } ?: WidgetContent.Empty
    }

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
