package app.luma.gallery.mcp

import app.luma.gallery.data.AlbumPrefs
import app.luma.gallery.data.ExifFacts
import app.luma.gallery.data.Library
import app.luma.gallery.data.Media
import app.luma.gallery.edit.CollageLayout
import app.luma.gallery.edit.EditOp
import app.luma.gallery.edit.ScanMode
import app.luma.gallery.index.ContentSearch
import app.luma.gallery.index.Phrase
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** What the tools read and change; the app gives the real one, tests a fake. */
interface GalleryData {
    suspend fun media(): List<Media>
    fun favorites(): Set<String>
    fun setFavorite(key: String, on: Boolean)
    /** «Eliminado recientemente» (with when each expires). */
    suspend fun trash(): List<Media> = emptyList()
    /** Album order, «Otros» and covers; and the bursts kept whole. */
    fun albumPrefs(): AlbumPrefs = AlbumPrefs()
    fun setAlbumPrefs(prefs: AlbumPrefs) {}
    fun keptBursts(): Set<String> = emptySet()
    /** What the camera wrote in a photo. */
    suspend fun exif(item: Media): ExifFacts? = null
    /** GPS found so far by Álbumes › Lugares (key → lat, lon; null = the photo has none). */
    fun places(): Map<String, Pair<Double, Double>?> = emptyMap()
    /** Makes a new file (never touches the original); returns its name or folder, null if it failed. */
    suspend fun make(what: Making): String? = null
    /**
     * Moves [items] into [album] (null: out of any album, into Pictures / Movies) once the person confirms on the
     * phone (Android's write request); [from] is the album renamed, merged or removed, so its settings follow.
     * Returns how many wait for that confirmation.
     */
    fun askMove(items: List<Media>, album: String?, from: String? = null): Int = 0
    /** Copies [items] into [album] (new files; the originals stay). Returns how many were copied. */
    suspend fun copy(items: List<Media>, album: String): Int = 0
    /** «Encuadre sugerido» of a photo (box, score), best first. */
    /** The text of a QR code in a photo, null when it has none. */
    suspend fun readQr(item: Media): String? = null
    suspend fun cropIdeas(item: Media, ratio: Float?): List<Pair<app.luma.gallery.edit.Box, Float>> = emptyList()
    /** «Encuadre sugerido» with its rule (thirds, centre, diagonal), best first; by default the thirds ones. */
    suspend fun cropProposals(item: Media, ratio: Float?): List<app.luma.gallery.edit.CropIdea> =
        cropIdeas(item, ratio).map { (b, s) -> app.luma.gallery.edit.CropIdea(b, s) }
    /** The photos whose original Luma kept before replacing them («Restaurar original»). */
    fun originals(): Set<String> = emptySet()
    /**
     * Asks the person on the phone to put [item]'s kept original back (Android's write confirmation first).
     * False when no original is kept. Nothing is restored here.
     */
    fun askRestore(item: Media): Boolean = false
    /** The photo looked at on the phone (light, clipping, colour cast, what «Auto» would do, faces); null if unreadable. */
    suspend fun analyze(item: Media): app.luma.gallery.edit.PhotoLook? = null
}

/** A new file an AI asked for. */
sealed class Making {
    data class Collage(val items: List<Media>, val layout: CollageLayout) : Making()
    data class Gif(val item: Media, val startMs: Long, val endMs: Long) : Making()
    data class Trim(val item: Media, val startMs: Long, val endMs: Long) : Making()
    data class Scan(val items: List<Media>, val mode: ScanMode, val pdf: Boolean) : Making()
    data class Edit(val item: Media, val ops: List<EditOp>) : Making()
    data class MotionVideo(val item: Media) : Making()
    data class Pdf(val items: List<Media>) : Making()
    /** A copy of a motion photo without its video. */
    data class Still(val item: Media) : Making()
}

/** An expected failure the AI can read (structuredContent.error.code), never a crash. */
class ToolFailure(val code: String, message: String) : Exception(message)

/**
 * Luma's MCP tools. The AI gets what is known about each photo (date, album, name, favorite), never the picture itself.
 * Tools that change something need a WRITE token; moving files also waits for the person on the phone.
 */
object GalleryTools {
    class Tool(val name: String, val description: String, val write: Boolean, val schema: JSONObject)

    fun schema(vararg props: Pair<String, JSONObject>, required: List<String> = emptyList()) = JSONObject()
        .put("type", "object").put("properties", JSONObject().apply { props.forEach { (k, v) -> put(k, v) } })
        .put("required", JSONArray(required)).put("additionalProperties", false)
    fun str(d: String) = JSONObject().put("type", "string").put("description", d)
    fun int(d: String, max: Int) = JSONObject().put("type", "integer").put("minimum", 1).put("maximum", max).put("description", d)

    private val TYPE = JSONObject().put("type", "string").put("enum", JSONArray(listOf("all", "photo", "video"))).put("description", "Default all")
    private val ORDER = JSONObject().put("type", "string").put("enum", JSONArray(listOf("newest", "oldest"))).put("description", "Default newest")

    private val base = listOf(
        Tool("gallery_search", "Search the user's photos and videos with a phrase (Spanish or English): dates ('marzo 2024', " +
            "'el verano pasado', 'ayer'), type ('videos', 'fotos', 'capturas', 'favoritas') and words of the file or album name " +
            "(every word must match, accents ignored, e.g. 'videos de WhatsApp de enero'). Returns ids, date, album and what was " +
            "understood; never the image.",
            false, schema("query" to str("Words to look for"), "limit" to int("Max results (default 20)", 50), required = listOf("query"))),
        Tool("gallery_recent", "The newest (or oldest) photos and videos, optionally of one album or only photos / videos.", false,
            schema("album" to str("Album (folder) name; omit for all"), "type" to TYPE, "order" to ORDER, "limit" to int("Max results (default 20)", 50))),
        Tool("gallery_by_date", "Photos and videos taken between two dates (YYYY-MM-DD, both included), e.g. a trip or a birthday.",
            false, schema("from" to str("First day, YYYY-MM-DD"), "to" to str("Last day, YYYY-MM-DD (default: same as from)"),
                "type" to TYPE, "order" to ORDER, "album" to str("Album (folder) name; omit for all"),
                "limit" to int("Max results (default 20)", 50), required = listOf("from"))),
        Tool("gallery_albums", "The albums (folders) with how many items each has, plus Favorites.", false, schema()),
        Tool("gallery_info", "Everything known about one photo or video by id: date, album, size, resolution, length, favorite " +
            "and, for photos, the camera's data (camera, aperture, exposure, ISO, focal length and its 35 mm equivalent, flash, " +
            "white balance, GPS when allowed).",
            false, schema("id" to str("Id from another gallery tool (e.g. i1234)"), required = listOf("id"))),
        Tool("gallery_stats", "Totals: photos, videos, albums and favorites.",
            false, schema()),
        Tool("gallery_favorite", "Mark or unmark a photo as favorite.", true,
            schema("id" to str("Photo id"), "favorite" to JSONObject().put("type", "boolean"), required = listOf("id", "favorite"))),
    )

    val all: List<Tool> get() = base + StudioTools.all + AlbumTools.all + EditTools.all

    fun available(access: Access) = all.filter { !it.write || access == Access.WRITE }

    suspend fun call(name: String, args: JSONObject, access: Access, data: GalleryData): JSONObject {
        val tool = all.firstOrNull { it.name == name } ?: throw ToolFailure("UNKNOWN_TOOL", "No tool called $name.")
        if (tool.write && access != Access.WRITE) throw ToolFailure("READ_ONLY", "This token is read-only.")
        val media = data.media()
        if (StudioTools.all.any { it.name == name }) return StudioTools.call(name, args, media, data)
        if (AlbumTools.all.any { it.name == name }) return AlbumTools.call(name, args, media, data)
        if (EditTools.all.any { it.name == name }) return EditTools.call(name, args, media, data)
        return when (name) {
            "gallery_search" -> {
                val query = args.optString("query").trim().take(200).ifEmpty { throw ToolFailure("INVALID_ARGUMENT", "query is required.") }
                val phrase = Phrase.parse(query)
                val found = Phrase.search(query, media, data.favorites())
                val words = ContentSearch.tokens(phrase.words.joinToString(" "))
                JSONObject().put("query", query).put("total", found.size)
                    .put("understood", JSONObject().put("words", JSONArray(phrase.words)).put("from", phrase.from?.toString() ?: JSONObject.NULL)
                        .put("to", phrase.to?.toString() ?: JSONObject.NULL).put("type", phrase.type.name.lowercase())
                        .put("favorites", phrase.favorites).put("screenshots", phrase.screenshots))
                    .put("results", JSONArray(found.take(limit(args)).map { describe(it, data).put("matched", JSONArray(words + phrase.understood)) }))
            }
            "gallery_recent" -> list(media, args, data, null)
            "gallery_by_date" -> {
                val from = day(args.optString("from"), "from")
                val to = args.optString("to").takeIf { it.isNotBlank() }?.let { day(it, "to") } ?: from
                if (to.isBefore(from)) throw ToolFailure("INVALID_ARGUMENT", "to is before from.")
                val zone = ZoneId.systemDefault()
                list(media, args, data) { m -> Instant.ofEpochMilli(m.takenAt).atZone(zone).toLocalDate().let { !it.isBefore(from) && !it.isAfter(to) } }
                    .put("from", from.toString()).put("to", to.toString())
            }
            "gallery_albums" -> {
                val (pinned, more) = Library.albums(media, data.favorites())
                JSONObject().put("albums", JSONArray((pinned + more).map { JSONObject().put("name", it.id).put("count", it.count) }))
            }
            "gallery_info" -> {
                val item = find(media, args)
                describe(item, data).put("size", item.size).put("width", item.width).put("height", item.height)
                    .apply { if (item.isVideo) put("duration", Library.duration(item.durationMs)) }
                    .apply { if (!item.isVideo) data.exif(item)?.let { put("exif", StudioTools.exif(it)) } }
            }
            "gallery_stats" -> {
                JSONObject().put("photos", media.count { !it.isVideo }).put("videos", media.count { it.isVideo })
                    .put("albums", Library.albums(media, data.favorites()).second.size).put("favorites", data.favorites().size)
            }
            else -> { // gallery_favorite
                val item = find(media, args)
                if (!args.has("favorite")) throw ToolFailure("INVALID_ARGUMENT", "favorite (true/false) is required.")
                data.setFavorite(item.key, args.getBoolean("favorite"))
                JSONObject().put("id", item.key).put("favorite", args.getBoolean("favorite"))
            }
        }
    }

    /** Album, photo/video and date filters, newest or oldest first. */
    private suspend fun list(media: List<Media>, args: JSONObject, data: GalleryData, keep: ((Media) -> Boolean)?): JSONObject {
        val album = args.optString("album").takeIf { it.isNotBlank() }
        val type = args.optString("type", "all").ifBlank { "all" }
        if (type !in setOf("all", "photo", "video")) throw ToolFailure("INVALID_ARGUMENT", "type is all, photo or video.")
        val order = args.optString("order", "newest").ifBlank { "newest" }
        if (order !in setOf("newest", "oldest")) throw ToolFailure("INVALID_ARGUMENT", "order is newest or oldest.")
        val found = Library.filter(media, data.favorites(), album)
            .filter { (type == "all" || it.isVideo == (type == "video")) && (keep == null || keep(it)) }
            .let { if (order == "oldest") it.reversed() else it }
        return JSONObject().put("total", found.size).put("results", JSONArray(found.take(limit(args)).map { describe(it, data) }))
    }

    fun day(text: String, name: String): LocalDate = runCatching { LocalDate.parse(text.trim()) }
        .getOrElse { throw ToolFailure("INVALID_ARGUMENT", "$name must be a date like 2026-11-20.") }

    fun limit(args: JSONObject) = args.optInt("limit", 20).coerceIn(1, 50)

    fun find(media: List<Media>, args: JSONObject, key: String = "id"): Media {
        val id = args.optString(key).ifEmpty { throw ToolFailure("INVALID_ARGUMENT", "$key is required.") }
        return media.firstOrNull { it.key == id } ?: throw ToolFailure("NOT_FOUND", "No photo or video with id $id.")
    }

    fun describe(item: Media, data: GalleryData) = JSONObject().put("id", item.key).put("name", item.name)
        .put("type", if (item.isVideo) "video" else "photo").put("taken", Instant.ofEpochMilli(item.takenAt).toString())
        .put("album", item.folder).put("favorite", item.key in data.favorites())
}
