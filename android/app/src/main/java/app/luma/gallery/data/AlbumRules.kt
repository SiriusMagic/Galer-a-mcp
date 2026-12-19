package app.luma.gallery.data

import java.time.Instant
import java.time.ZoneId

/** How «Más álbumes» is ordered. CUSTOM follows [AlbumPrefs.order] (changed with ↑ ↓). */
enum class AlbumSort { COUNT, NAME, NEWEST, OLDEST, CUSTOM }

/**
 * What the person chose for the albums, kept on the phone: the order, the albums sent to «Otros» (out of the main
 * list, not deleted) and the cover picked for an album or a year («year:2024»). Keys of [covers] are album ids.
 */
data class AlbumPrefs(
    val sort: AlbumSort = AlbumSort.COUNT,
    val order: List<String> = emptyList(),
    val others: Set<String> = emptySet(),
    val covers: Map<String, String> = emptyMap(),
    /** Photos taken out of a memory: «memory id/photo key» ([Memories.without]). */
    val memoryOut: Set<String> = emptySet(),
)

/** Why a typed album name can't be used. */
enum class NameProblem { EMPTY, TOO_LONG, BAD_CHARACTERS, DUPLICATE }

/** One year of the last pinch level: its cover and how many items it has. */
data class YearCover(val year: Int, val cover: Media, val count: Int)

/** Pure rules over the albums (tested). */
object AlbumRules {
    const val MAX_NAME = 40

    /** Covers chosen by the person; the main folders in the chosen order and the ones sent to «Otros». */
    fun arrange(pinned: List<Album>, more: List<Album>, media: List<Media>, prefs: AlbumPrefs): Triple<List<Album>, List<Album>, List<Album>> {
        val byKey = media.associateBy { it.key }
        fun cover(a: Album) = prefs.covers[a.id]?.let(byKey::get)?.let { a.copy(cover = it) } ?: a
        val sorted = sort(more.map(::cover), prefs)
        return Triple(pinned.map(::cover), sorted.filterNot { it.id in prefs.others }, sorted.filter { it.id in prefs.others })
    }

    fun sort(albums: List<Album>, prefs: AlbumPrefs): List<Album> = when (prefs.sort) {
        AlbumSort.COUNT -> albums.sortedWith(compareByDescending<Album> { it.count }.thenBy { it.name.lowercase() })
        AlbumSort.NAME -> albums.sortedBy { it.name.lowercase() }
        AlbumSort.NEWEST -> albums.sortedByDescending { it.cover?.takenAt ?: 0 }
        AlbumSort.OLDEST -> albums.sortedBy { it.cover?.takenAt ?: 0 }
        AlbumSort.CUSTOM -> {
            val rank = prefs.order.withIndex().associate { it.value to it.index }
            albums.sortedWith(compareBy<Album> { rank[it.id] ?: Int.MAX_VALUE }.thenByDescending { it.count })
        }
    }

    /** ↑ / ↓ on [id] in the shown list [shown] (ids): the new custom order. */
    fun move(shown: List<String>, id: String, delta: Int): List<String> {
        val i = shown.indexOf(id).takeIf { it >= 0 } ?: return shown
        val j = (i + delta).coerceIn(0, shown.lastIndex)
        return shown.toMutableList().apply { add(j, removeAt(i)) }
    }

    /** Sends [id] to «Otros» ([hide]) or brings it back. */
    fun setOthers(prefs: AlbumPrefs, id: String, hide: Boolean) = prefs.copy(others = if (hide) prefs.others + id else prefs.others - id)

    /** A new name for an album (new, renamed or the target of «Fusionar»): null when it is fine. */
    fun check(typed: String, existing: Collection<String>, current: String? = null): NameProblem? {
        val name = typed.trim()
        return when {
            name.isEmpty() -> NameProblem.EMPTY
            name.length > MAX_NAME -> NameProblem.TOO_LONG
            Library.badAlbumName(name) -> NameProblem.BAD_CHARACTERS
            existing.any { it.equals(name, true) && !it.equals(current, true) } -> NameProblem.DUPLICATE
            else -> null
        }
    }

    /** «Fusionar»: every item of [sources] that is not already in [target] (they are moved there). */
    fun mergePlan(media: List<Media>, sources: Collection<String>, target: String): List<Media> =
        media.filter { it.folder in sources && it.folder != target }

    /**
     * «Copiar a»: the items not already in [album] (by folder, or a file of the same name and size already there),
     * so copying twice makes no duplicates.
     */
    fun toCopy(items: List<Media>, album: String, media: List<Media>): List<Media> {
        val there = media.filter { it.folder.equals(album, true) }.map { it.name.lowercase() to it.size }.toSet()
        return items.filter { !it.folder.equals(album, true) && (it.name.lowercase() to it.size) !in there }
    }

    /** «Mover a»: the items not already in [album]. */
    fun toMove(items: List<Media>, album: String): List<Media> = items.filterNot { it.folder.equals(album, true) }

    /** An album renamed (or merged into [to]): its order place, «Otros» and cover follow it; [to] null forgets it. */
    fun renamed(prefs: AlbumPrefs, from: String, to: String?): AlbumPrefs = prefs.copy(
        order = prefs.order.mapNotNull { if (it == from) to else it }.distinct(),
        others = prefs.others.mapNotNull { if (it == from) to else it }.toSet(),
        covers = prefs.covers.mapNotNull { (k, v) -> if (k == from) to?.let { it to v } else k to v }.toMap())

    /**
     * Sliding the cover of [year] by [delta]: the next (or previous) photo of that year, newest first, going round.
     * Null when the year has no photo.
     */
    fun nextCover(media: List<Media>, year: Int, current: String?, delta: Int, zone: ZoneId = ZoneId.systemDefault()): String? {
        val photos = media.filter { !it.isVideo && Instant.ofEpochMilli(it.takenAt).atZone(zone).year == year }.sortedByDescending { it.takenAt }
        if (photos.isEmpty()) return null
        val i = photos.indexOfFirst { it.key == current }.coerceAtLeast(0)
        return photos[Math.floorMod(i + delta, photos.size)].key
    }

    /**
     * One card per year, newest first. The cover is the one picked by the person («year:2024» in [covers]), else a
     * favorite photo, else the photo with the most pixels; ties go to the newest.
     */
    fun years(media: List<Media>, favorites: Set<String>, covers: Map<String, String> = emptyMap(), zone: ZoneId = ZoneId.systemDefault()): List<YearCover> =
        media.groupBy { Instant.ofEpochMilli(it.takenAt).atZone(zone).year }.toSortedMap(compareByDescending { it }).map { (year, items) ->
            val chosen = covers["year:$year"]?.let { k -> items.firstOrNull { it.key == k } }
            val best = chosen ?: items.sortedWith(compareByDescending<Media> { !it.isVideo }.thenByDescending { it.key in favorites }
                .thenByDescending { it.width.toLong() * it.height }.thenByDescending { it.takenAt }).first()
            YearCover(year, best, items.size)
        }
}
