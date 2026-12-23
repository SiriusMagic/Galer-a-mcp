package app.luma.gallery.mcp

import app.luma.gallery.data.AlbumPrefs
import app.luma.gallery.data.AlbumRules
import app.luma.gallery.data.AlbumSort
import app.luma.gallery.data.Library
import app.luma.gallery.data.Media
import app.luma.gallery.data.Memories
import app.luma.gallery.data.Memory
import app.luma.gallery.data.Veil
import org.json.JSONObject

/** What a [Plan] writes. */
sealed class Change {
    data class Favorite(val on: Boolean) : Change()
    data class Albums(val before: AlbumPrefs, val after: AlbumPrefs) : Change()
    /** Into [album] (null: out of any album); [from]: the album renamed, merged or removed, whose settings follow. */
    data class Move(val album: String?, val from: String? = null) : Change()
    data class Copy(val album: String) : Change()
    data object Restore : Change()
}

/**
 * What a question of an AI would do to the gallery as it is now: every photo it touches ([items]) and what is written
 * ([change]). Two of them are equal only if nothing changed in between, so what runs is what was on the screen. [album]: the
 * one it is about (or «year:2024»); [cover]: the cover it has; [memory]: the one it is about. [there]: how many were already done.
 */
data class Plan(val tool: String, val items: List<Media>, val change: Change, val album: String? = null, val cover: Media? = null,
    val memory: Memory? = null, val there: Int = 0) {
    /** Nothing would change: nothing to ask. */
    val empty get() = when (change) {
        is Change.Albums -> change.before == change.after
        else -> items.isEmpty()
    }

    companion object {
        const val MAX_IDS = 200

        /** [tool] of [GalleryTools.ASKING] worked out with the gallery as it is; nothing is written. */
        suspend fun of(tool: String, args: JSONObject, data: GalleryData): Plan {
            val media = data.media()
            val prefs = data.albumPrefs()
            return when (tool) {
                "gallery_favorite" -> {
                    val item = GalleryTools.find(media, args)
                    if (!args.has("favorite")) throw ToolFailure("INVALID_ARGUMENT", "favorite (true/false) is required.")
                    val on = args.optBoolean("favorite")
                    Plan(tool, listOf(item).filter { (it.key in data.favorites()) != on }, Change.Favorite(on))
                }
                "gallery_album_cover" -> {
                    val album = args.optString("album").trim().ifEmpty { throw ToolFailure("INVALID_ARGUMENT", "album is required.") }
                    val year = album.removePrefix("year:").takeIf { it != album }?.toIntOrNull()
                    val current = if (year != null) AlbumRules.years(media, data.favorites(), prefs.covers).firstOrNull { it.year == year }?.cover
                        else Library.albums(media, data.favorites()).let { (p, m) -> p + m }.firstOrNull { it.id == album && !Veil.hides(it.id) }?.let { a ->
                            prefs.covers[a.id]?.let { k -> media.firstOrNull { it.key == k } } ?: a.cover
                        }
                    if (current == null) throw noAlbum(album)
                    val photo = args.optString("photo").takeIf { it.isNotBlank() }?.let { GalleryTools.find(media, args, "photo") }
                    Plan(tool, listOfNotNull(photo), Change.Albums(prefs, prefs.copy(covers = if (photo == null) prefs.covers - album else prefs.covers + (album to photo.key))), album, current)
                }
                "gallery_album_set_visible" -> {
                    val album = folder(args, media)
                    if (!args.has("visible")) throw ToolFailure("INVALID_ARGUMENT", "visible (true/false) is required.")
                    Plan(tool, emptyList(), Change.Albums(prefs, AlbumRules.setOthers(prefs, album, !args.optBoolean("visible"))), album)
                }
                "gallery_album_reorder" -> {
                    val sort = runCatching { AlbumSort.valueOf(args.optString("sort").uppercase()) }.getOrElse { throw ToolFailure("INVALID_ARGUMENT", "sort is count, name, newest, oldest or custom.") }
                    val order = StudioTools.strings(args, "order").distinct()
                    if (sort == AlbumSort.CUSTOM && order.isEmpty()) throw ToolFailure("INVALID_ARGUMENT", "custom needs order.")
                    if (sort == AlbumSort.CUSTOM) { val real = folders(media); order.firstOrNull { it !in real }?.let { throw noAlbum(it) } }
                    Plan(tool, emptyList(), Change.Albums(prefs, prefs.copy(sort = sort, order = if (sort == AlbumSort.CUSTOM) order else prefs.order)))
                }
                "gallery_memory_remove" -> {
                    val id = args.optString("memory")
                    val memory = Memories.build(media).firstOrNull { it.id == id } ?: throw ToolFailure("NOT_FOUND", "No memory $id.")
                    val ids = StudioTools.strings(args, "ids").toSet()
                    val back = args.optBoolean("back", false)
                    val items = memory.items.filter { it.key in ids }
                    if (items.isEmpty()) throw ToolFailure("INVALID_ARGUMENT", "ids must be photos of that memory.")
                    val after = if (back) prefs.memoryOut - items.map { "$id/${it.key}" }.toSet() else Memories.remove(prefs.memoryOut, id, items.map { it.key })
                    Plan(tool, items, Change.Albums(prefs, prefs.copy(memoryOut = after)), memory = memory)
                }
                "gallery_copy" -> {
                    val (items, album) = AlbumTools.itemsAndAlbum(args, media)
                    val todo = AlbumRules.toCopy(items, album, media)
                    Plan(tool, todo, Change.Copy(album), album, there = items.size - todo.size)
                }
                "gallery_move" -> {
                    val (items, album) = AlbumTools.itemsAndAlbum(args, media)
                    val todo = AlbumRules.toMove(items, album)
                    Plan(tool, todo, Change.Move(album), album, there = items.size - todo.size)
                }
                "gallery_album_rename" -> {
                    val album = folder(args, media)
                    val to = args.optString("name").trim()
                    AlbumTools.newName(to, Library.albums(media, data.favorites()).second.map { it.name }, album)
                    Plan(tool, media.filter { it.folder == album && to != album }, Change.Move(to, album), album)
                }
                "gallery_album_merge" -> {
                    val album = folder(args, media)
                    val into = folder(args, media, "into")
                    if (into.equals(album, true)) throw ToolFailure("INVALID_ARGUMENT", "album and into must be different.")
                    Plan(tool, AlbumRules.mergePlan(media, listOf(album), into), Change.Move(into, album), album)
                }
                "gallery_album_delete" -> folder(args, media).let { album -> Plan(tool, media.filter { it.folder == album }, Change.Move(null, album), album) }
                "gallery_edit_restore" -> {
                    val item = StudioTools.photo(media, args)
                    if (item.key !in data.originals()) throw ToolFailure("NO_ORIGINAL", "Luma kept no original of that photo.")
                    Plan(tool, listOf(item), Change.Restore)
                }
                else -> throw ToolFailure("UNKNOWN_TOOL", "No tool called $tool.")
            }.also {
                if (!data.canWrite && (it.change is Change.Move || it.change is Change.Restore)) throw ToolFailure("UNSUPPORTED", "Moving files and restoring an original need Android 11 or newer.")
            }
        }

        private fun folders(media: List<Media>) = Library.albums(media, emptySet()).second.map { it.id }.filterNot(Veil::hides).toSet()

        /**
         * A folder album that exists (system albums such as Cámara are not renamed, merged or removed). One whose name is
         * partly hidden answers as one that isn't there, so its name can't be guessed.
         */
        private fun folder(args: JSONObject, media: List<Media>, key: String = "album"): String {
            val name = args.optString(key).trim().ifEmpty { throw ToolFailure("INVALID_ARGUMENT", "$key is required.") }
            return if (name in folders(media)) name else throw noAlbum(name)
        }

        private fun noAlbum(name: String) = ToolFailure("NOT_FOUND", "No album ${name.take(60)} that can be changed from here (one whose name comes with •••• is changed in Luma).")
    }
}
