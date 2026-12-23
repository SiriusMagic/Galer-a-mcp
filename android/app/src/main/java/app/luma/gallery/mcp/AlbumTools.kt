package app.luma.gallery.mcp

import app.luma.gallery.data.AlbumRules
import app.luma.gallery.data.Library
import app.luma.gallery.data.Media
import app.luma.gallery.data.Veil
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
 * Tools that copy, move and reorganize (they only ask: [GalleryTools.ASKING], worked out in [Plan]), plus a PDF, a still copy
 * and a few that only read (crop ideas, QR codes). Moving files also gets Android's own confirmation after the person's.
 * Nothing is ever deleted here.
 */
object AlbumTools {
    private fun arr(d: String) = JSONObject().put("type", "array").put("items", JSONObject().put("type", "string")).put("description", d)
    private val IDS = "ids" to arr("Photo or video ids")
    private val ALBUM = "album" to str("Album (folder) name, from gallery_albums")

    val all = listOf(
        Tool("gallery_copy", "Copies photos or videos into an album (created if new). Items already there are skipped, so " +
            "copying twice makes no duplicates. The originals stay where they are.", true, schema(IDS, ALBUM, required = listOf("ids", "album"))),
        Tool("gallery_move", "Moves photos or videos into an album (created if new).",
            true, schema(IDS, ALBUM, required = listOf("ids", "album"))),
        Tool("gallery_album_rename", "Renames a folder album (its items move to the new name).",
            true, schema(ALBUM, "name" to str("New name"), required = listOf("album", "name"))),
        Tool("gallery_album_merge", "Merges one folder album into another: its items move there.",
            true, schema(ALBUM, "into" to str("Album that stays"), required = listOf("album", "into"))),
        Tool("gallery_album_delete", "Removes only the album: its photos and videos stay in Fotos (moved to Pictures / " +
            "Movies). To delete the photos themselves the person uses the phone.", true,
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
            "Nothing is opened. Keys inside it (Wi-Fi passwords, sign-in links, second-factor seeds) come as ••••.", false, schema("id" to str("Photo id"), required = listOf("id"))),
        Tool("gallery_motion_off", "Saves a copy of a motion photo without its video (a still photo). The original is untouched.",
            true, schema("id" to str("Photo id"), required = listOf("id"))),
    )

    suspend fun call(name: String, args: JSONObject, media: List<Media>, data: GalleryData): JSONObject = when (name) {
        "gallery_export_pdf" -> {
            val items = strings(args, "ids").map { id -> media.firstOrNull { it.key == id && !it.isVideo } ?: throw ToolFailure("NOT_FOUND", "No photo $id.") }
            if (items.isEmpty() || items.size > PdfPages.MAX) throw ToolFailure("INVALID_ARGUMENT", "ids takes 1 to ${PdfPages.MAX} photos.")
            made(data.make(Making.Pdf(items))).put("pages", items.size)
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
            JSONObject().put("id", item.key).put("text", Veil.qr(text)).put("kind", app.luma.gallery.data.Qr.kind(text).name.lowercase())
        }
        else -> made(data.make(Making.Still(photo(media, args))), "NO_MOTION_VIDEO", "That photo has no video inside.") // gallery_motion_off
    }

    private fun box(b: Box) = JSONObject().put("left", r(b.left)).put("top", r(b.top)).put("right", r(b.right)).put("bottom", r(b.bottom))
    private fun r(v: Float) = Math.round(v * 1000) / 1000.0

    fun itemsAndAlbum(args: JSONObject, media: List<Media>): Pair<List<Media>, String> {
        val ids = strings(args, "ids")
        if (ids.isEmpty() || ids.size > Plan.MAX_IDS) throw ToolFailure("INVALID_ARGUMENT", "ids takes 1 to ${Plan.MAX_IDS} items.")
        val items = ids.distinct().map { id -> find(media, JSONObject().put("id", id)) }
        val album = args.optString("album").trim()
        newName(album, emptyList())
        return items to album
    }

    /** A name for an album: one that would go out hidden is refused, so writing it can't tell whether it exists. */
    fun newName(name: String, existing: Collection<String>, current: String? = null) {
        if (Veil.hides(name)) throw ToolFailure("HIDDEN_TEXT", "That album name looks like it holds a code or hidden text (••••). The person can write it in Luma.")
        val p = AlbumRules.check(name, existing, current)
        if (p != null) throw ToolFailure("INVALID_ARGUMENT", when (p) {
            NameProblem.EMPTY -> "The album name is empty."
            NameProblem.TOO_LONG -> "The album name is longer than ${AlbumRules.MAX_NAME} characters."
            NameProblem.BAD_CHARACTERS -> "The album name has / \\\\ : * ? \" < > | or is only dots."
            NameProblem.DUPLICATE -> "There is already an album with that name."
        })
    }
}
