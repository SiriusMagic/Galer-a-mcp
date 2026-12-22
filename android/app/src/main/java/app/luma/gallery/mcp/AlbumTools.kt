package app.luma.gallery.mcp

import app.luma.gallery.data.AlbumRules
import app.luma.gallery.data.Library
import app.luma.gallery.data.Media
import app.luma.gallery.data.Memories
import app.luma.gallery.data.NameProblem
import app.luma.gallery.data.PdfPages
import app.luma.gallery.edit.Box
import app.luma.gallery.mcp.GalleryTools.Tool
import app.luma.gallery.mcp.GalleryTools.find
import app.luma.gallery.mcp.GalleryTools.schema
import app.luma.gallery.mcp.GalleryTools.str
import app.luma.gallery.mcp.StudioTools.made
import app.luma.gallery.mcp.StudioTools.photo
import app.luma.gallery.mcp.StudioTools.strings
import org.json.JSONArray
import org.json.JSONObject

/**
 * Tools that move, copy and reorganize (WRITE), plus a few that only read (crop ideas, QR codes). Copies and PDFs are
 * new files. Moving, renaming, merging and removing
 * an album move files, so Luma asks the person on the phone first (Android's confirmation): the answer says how many
 * wait for it, never that they moved. Nothing is ever deleted here.
 */
object AlbumTools {
    private fun arr(d: String) = JSONObject().put("type", "array").put("items", JSONObject().put("type", "string")).put("description", d)
    private val IDS = "ids" to arr("Photo or video ids")
    private val ALBUM = "album" to str("Album (folder) name, from gallery_albums")

    val all = listOf(
        Tool("gallery_copy", "Copies photos or videos into an album (created if new). Items already there are skipped, so " +
            "copying twice makes no duplicates. The originals stay where they are.", true, schema(IDS, ALBUM, required = listOf("ids", "album"))),
        Tool("gallery_move", "Moves photos or videos into an album (created if new). The person confirms on the phone first.",
            true, schema(IDS, ALBUM, required = listOf("ids", "album"))),
        Tool("gallery_album_rename", "Renames a folder album (its items move to the new name; the person confirms on the phone).",
            true, schema(ALBUM, "name" to str("New name"), required = listOf("album", "name"))),
        Tool("gallery_album_merge", "Merges one folder album into another: its items move there (the person confirms on the phone).",
            true, schema(ALBUM, "into" to str("Album that stays"), required = listOf("album", "into"))),
        Tool("gallery_album_delete", "Removes only the album: its photos and videos stay in Fotos (moved to Pictures / Movies, " +
            "the person confirms on the phone). To delete the photos themselves the person uses the phone.", true,
            schema(ALBUM, required = listOf("album"))),
        Tool("gallery_export_pdf", "Makes one PDF (Documents/Luma) with the given photos as pages, in that order (at most ${PdfPages.MAX}).",
            true, schema(IDS, required = listOf("ids"))),
        Tool("gallery_memory_remove", "Takes photos out of a memory from gallery_memories (they stay in the gallery), or puts them back.",
            true, schema("memory" to str("Memory id"), IDS, "back" to JSONObject().put("type", "boolean").put("description", "true = put back"),
                required = listOf("memory", "ids"))),
        Tool("gallery_crop_suggest", "Suggests up to 5 crops of a photo, each placing where the photo has most detail on a thirds point, " +
            "in the middle or along a diagonal (rule: thirds|center|diagonal; " +
            "no AI). Each crop can be applied with gallery_edit_apply {op:crop}.", false,
            schema("id" to str("Photo id"), "ratio" to str("Shape like 1:1, 4:5, 16:9; default the photo's"), required = listOf("id"))),
        Tool("gallery_qr_read", "Reads the QR code in a photo, on the phone (no network): its text and kind (link, email, phone, wifi, text). " +
            "Nothing is opened.", false, schema("id" to str("Photo id"), required = listOf("id"))),
        Tool("gallery_motion_off", "Saves a copy of a motion photo without its video (a still photo). The original is untouched.",
            true, schema("id" to str("Photo id"), required = listOf("id"))),
    )

    suspend fun call(name: String, args: JSONObject, media: List<Media>, data: GalleryData): JSONObject = when (name) {
        "gallery_copy" -> {
            val (items, album) = itemsAndAlbum(args, media)
            val todo = AlbumRules.toCopy(items, album, media)
            JSONObject().put("album", album).put("copied", if (todo.isEmpty()) 0 else data.copy(todo, album)).put("already_there", items.size - todo.size)
        }
        "gallery_move" -> {
            val (items, album) = itemsAndAlbum(args, media)
            val todo = AlbumRules.toMove(items, album)
            waiting(data.askMove(todo, album)).put("album", album).put("already_there", items.size - todo.size)
        }
        "gallery_album_rename" -> {
            val album = folder(args, media)
            val newName = args.optString("name").trim()
            problem(AlbumRules.check(newName, Library.albums(media, data.favorites()).second.map { it.name }, album))
            waiting(data.askMove(items(media, album), newName, album)).put("album", album).put("new_name", newName)
        }
        "gallery_album_merge" -> {
            val album = folder(args, media)
            val into = folder(args, media, "into")
            if (into.equals(album, true)) throw ToolFailure("INVALID_ARGUMENT", "album and into must be different.")
            waiting(data.askMove(AlbumRules.mergePlan(media, listOf(album), into), into, album)).put("album", album).put("into", into)
        }
        "gallery_album_delete" -> {
            val album = folder(args, media)
            waiting(data.askMove(items(media, album), null, album)).put("album", album).put("photos_kept", true)
        }
        "gallery_export_pdf" -> {
            val items = strings(args, "ids").map { id -> media.firstOrNull { it.key == id && !it.isVideo } ?: throw ToolFailure("NOT_FOUND", "No photo $id.") }
            if (items.isEmpty() || items.size > PdfPages.MAX) throw ToolFailure("INVALID_ARGUMENT", "ids takes 1 to ${PdfPages.MAX} photos.")
            made(data.make(Making.Pdf(items))).put("pages", items.size)
        }
        "gallery_memory_remove" -> {
            val id = args.optString("memory")
            val memory = Memories.build(media).firstOrNull { it.id == id } ?: throw ToolFailure("NOT_FOUND", "No memory $id.")
            val keys = strings(args, "ids").filter { k -> memory.items.any { it.key == k } }
            if (keys.isEmpty()) throw ToolFailure("INVALID_ARGUMENT", "ids must be photos of that memory.")
            val prefs = data.albumPrefs()
            val out = if (args.optBoolean("back", false)) prefs.memoryOut - keys.map { "$id/$it" }.toSet() else Memories.remove(prefs.memoryOut, id, keys)
            data.setAlbumPrefs(prefs.copy(memoryOut = out))
            JSONObject().put("memory", id).put("left", Memories.without(listOf(memory), out).firstOrNull()?.items?.size ?: 0)
        }
        "gallery_crop_suggest" -> {
            val item = photo(media, args)
            val ratio = args.optString("ratio").takeIf { it.isNotBlank() }?.let {
                runCatching { app.luma.gallery.edit.EditOps.ratio(it) }.getOrElse { e -> throw ToolFailure("INVALID_ARGUMENT", e.message ?: "Bad ratio.") }
            }
            val ideas = data.cropProposals(item, ratio)
            JSONObject().put("id", item.key).put("crops", JSONArray(ideas.map { i -> box(i.box).put("score", Math.round(i.score * 100) / 100.0).put("rule", i.rule.name.lowercase()) }))
        }
        "gallery_qr_read" -> {
            val item = photo(media, args)
            val text = data.readQr(item) ?: throw ToolFailure("NO_QR", "No QR code was found in that photo.")
            JSONObject().put("id", item.key).put("text", text).put("kind", app.luma.gallery.data.Qr.kind(text).name.lowercase())
        }
        else -> made(data.make(Making.Still(photo(media, args))), "NO_MOTION_VIDEO", "That photo has no video inside.") // gallery_motion_off
    }

    private fun box(b: Box) = JSONObject().put("left", r(b.left)).put("top", r(b.top)).put("right", r(b.right)).put("bottom", r(b.bottom))
    private fun r(v: Float) = Math.round(v * 1000) / 1000.0

    private fun waiting(n: Int) = JSONObject().put("waiting_confirmation", n).put("confirm_on_phone", n > 0)

    private fun items(media: List<Media>, album: String) = media.filter { it.folder == album }

    /** A folder album that exists (system albums such as Cámara are not renamed, merged or removed). */
    private fun folder(args: JSONObject, media: List<Media>, key: String = "album"): String {
        val name = args.optString(key).trim().ifEmpty { throw ToolFailure("INVALID_ARGUMENT", "$key is required.") }
        if (Library.albums(media, emptySet()).second.none { it.id == name }) throw ToolFailure("NOT_FOUND", "No folder album $name.")
        return name
    }

    private fun itemsAndAlbum(args: JSONObject, media: List<Media>): Pair<List<Media>, String> {
        val ids = strings(args, "ids")
        if (ids.isEmpty() || ids.size > 200) throw ToolFailure("INVALID_ARGUMENT", "ids takes 1 to 200 items.")
        val items = ids.map { id -> find(media, JSONObject().put("id", id)) }
        val album = args.optString("album").trim()
        problem(AlbumRules.check(album, emptyList()))
        return items to album
    }

    private fun problem(p: NameProblem?) {
        if (p != null) throw ToolFailure("INVALID_ARGUMENT", when (p) {
            NameProblem.EMPTY -> "The album name is empty."
            NameProblem.TOO_LONG -> "The album name is longer than ${AlbumRules.MAX_NAME} characters."
            NameProblem.BAD_CHARACTERS -> "The album name has / \\\\ : * ? \" < > | or is only dots."
            NameProblem.DUPLICATE -> "There is already an album with that name."
        })
    }
}
