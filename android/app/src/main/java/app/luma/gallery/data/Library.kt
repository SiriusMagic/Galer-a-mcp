package app.luma.gallery.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import app.luma.gallery.index.ContentSearch as ContentSearchFold

/** Pinch levels of the Fotos grid: pinch in to see months, again for years (more, smaller photos). */
/** COVERS is the last pinch: one big card per year with its cover. */
enum class Zoom(val columns: Int) {
    DAY(4), MONTH(6), YEAR(10), COVERS(1);
    fun coarser() = entries.getOrElse(ordinal + 1) { this }
    fun finer() = entries.getOrElse(ordinal - 1) { this }
}

/** Pure rules over the loaded media (no Android calls, so they are unit tested). Favorites are keyed by [Media.key]. */
object Library {
    const val OTHERS = "Otros"
    fun builtIn(kind: AlbumKind) = "@" + kind.name.lowercase()

    fun isCamera(m: Media) = m.folder.equals("Camera", true) || m.folder.equals("DCIM", true)
    fun isScreenshot(m: Media) = m.folder.contains("screenshot", true) || m.folder.contains("captura", true)

    /** Folders the phone (or Luma) fills by itself become built-in albums; null for camera, screenshots and the rest. */
    fun systemKind(m: Media): AlbumKind? {
        val f = ContentSearchFold.fold(m.folder).replace(Regex("[^a-z]"), "")
        return when {
            isCamera(m) -> AlbumKind.CAMERA
            isScreenshot(m) -> AlbumKind.SCREENSHOTS
            "screenrecord" in f || "grabacionesdepantalla" in f || "grabaciondepantalla" in f -> AlbumKind.RECORDINGS
            f.startsWith("download") || f.startsWith("descarga") -> AlbumKind.DOWNLOADS
            "bluetooth" in f -> AlbumKind.BLUETOOTH
            f.startsWith("collage") -> AlbumKind.COLLAGES
            f.startsWith("escaneo") || f.startsWith("scan") -> AlbumKind.SCANS
            f.startsWith("recorte") || f.startsWith("cutout") || f.startsWith("crop") || f.startsWith("sticker") -> AlbumKind.CUTOUTS
            else -> null
        }
    }

    /** The built-in albums that come from a folder kind, in the order they are shown. */
    val FOLDER_KINDS = listOf(AlbumKind.RECORDINGS, AlbumKind.DOWNLOADS, AlbumKind.BLUETOOTH, AlbumKind.COLLAGES, AlbumKind.SCANS, AlbumKind.CUTOUTS)

    /** Built-in albums (Todas always, then Favoritas…, only those with something in them) and the folders, biggest first. */
    fun albums(media: List<Media>, favorites: Set<String>): Pair<List<Album>, List<Album>> {
        fun album(kind: AlbumKind, items: List<Media>) = Album(builtIn(kind), kind.name, items.size, items.maxByOrNull { it.takenAt }, kind)
        val kinds = media.associate { it.key to systemKind(it) }
        val pinned = listOf(album(AlbumKind.ALL, media)) + (listOf(
            AlbumKind.FAVORITES to media.filter { it.key in favorites }, AlbumKind.CAMERA to media.filter(::isCamera),
            AlbumKind.VIDEOS to media.filter { it.isVideo }, AlbumKind.SCREENSHOTS to media.filter(::isScreenshot),
        ) + FOLDER_KINDS.map { kind -> kind to media.filter { kinds[it.key] == kind } })
            .filter { it.second.isNotEmpty() }.map { (kind, items) -> album(kind, items) }
        val more = media.filter { kinds[it.key] == null }.groupBy { it.folder.ifBlank { OTHERS } }
            .map { (name, items) -> Album(name, name, items.size, items.maxByOrNull { it.takenAt }) }
            .sortedWith(compareByDescending<Album> { it.count }.thenBy { it.name.lowercase() })
        return pinned to more
    }

    /** Items of one album ([album] null = all), matching [query] in the name or folder, newest first. */
    fun filter(media: List<Media>, favorites: Set<String>, album: String?, query: String = ""): List<Media> {
        val words = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        return media.filter { item ->
            val inAlbum = when (album) {
                null, builtIn(AlbumKind.ALL) -> true
                builtIn(AlbumKind.CAMERA) -> isCamera(item)
                builtIn(AlbumKind.VIDEOS) -> item.isVideo
                builtIn(AlbumKind.SCREENSHOTS) -> isScreenshot(item)
                builtIn(AlbumKind.FAVORITES) -> item.key in favorites
                in FOLDER_KINDS.map(::builtIn) -> builtIn(systemKind(item) ?: AlbumKind.FOLDER) == album
                else -> item.folder.ifBlank { OTHERS } == album
            }
            val text = "${item.name} ${item.folder}".lowercase()
            inAlbum && words.all { it in text }
        }.sortedByDescending { it.takenAt }
    }

    /** The Fotos tab: one section per day, newest first. */
    fun byDay(media: List<Media>, zone: ZoneId = ZoneId.systemDefault()) = sections(media, Zoom.DAY, zone)

    /** Sections for a pinch level: per day, month (first day of it) or year (1 January), newest first. */
    fun sections(media: List<Media>, zoom: Zoom, zone: ZoneId = ZoneId.systemDefault()): List<Pair<LocalDate, List<Media>>> =
        media.sortedByDescending { it.takenAt }.groupBy {
            val day = Instant.ofEpochMilli(it.takenAt).atZone(zone).toLocalDate()
            when (zoom) { Zoom.DAY -> day; Zoom.MONTH -> day.withDayOfMonth(1); Zoom.YEAR, Zoom.COVERS -> day.withDayOfYear(1) }
        }.toList()

    /** Whole days left before Android empties [item] from the trash (rounded up; 0 when due or unknown). */
    fun daysLeft(item: Media, nowMs: Long = System.currentTimeMillis()): Int {
        if (item.expiresAt <= 0) return 0
        val left = item.expiresAt * 1000 - nowMs
        return if (left <= 0) 0 else ((left + DAY_MS - 1) / DAY_MS).toInt()
    }
    const val DAY_MS = 86_400_000L

    /** «01:09» or «1:02:03». */
    fun duration(ms: Long): String {
        val s = ms / 1000
        return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%02d:%02d".format(s / 60, s % 60)
    }

    /** A folder name Android accepts: no slashes or control characters, trimmed, at most 60 characters. */
    fun safeName(name: String): String = name.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), " ").replace(Regex("\\s+"), " ")
        .trim().trim('.').take(60).ifBlank { "Luma" }

    /**
     * A typed album name Android would not keep as written: it has / \ : * ? " < > | or is only dots. Said under the box
     * («Nuevo álbum») and Mover / Copiar wait; an empty box is not an error yet.
     */
    fun badAlbumName(typed: String): Boolean =
        typed.isNotBlank() && (Regex("[\\\\/:*?\"<>|\\p{Cntrl}]").containsMatchIn(typed) || typed.trim().trim('.').isBlank())

    /** «IMG_001.heic» → «IMG_001 editada.jpg» (the editor always saves JPEG; Android adds « (1)» if it already exists). */
    fun editedName(original: String): String = safeName(original.substringBeforeLast('.').ifBlank { "Foto" }).take(50) + " editada.jpg"

    fun toggle(favorites: Set<String>, item: Media): Set<String> =
        if (item.key in favorites) favorites - item.key else favorites + item.key
}
