package app.luma.gallery.mcp

import app.luma.gallery.data.AlbumPrefs
import app.luma.gallery.data.ExifFacts
import app.luma.gallery.data.Library
import app.luma.gallery.data.Media
import app.luma.gallery.data.Veil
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
    /** «Eliminado recientemente» (with when each expires). */
    suspend fun trash(): List<Media> = emptyList()
    /** Album order, «Otros» and covers; and the bursts kept whole. */
    fun albumPrefs(): AlbumPrefs = AlbumPrefs()
    fun keptBursts(): Set<String> = emptySet()
    /** What the camera wrote in a photo. */
    suspend fun exif(item: Media): ExifFacts? = null
    /** GPS found so far by Álbumes › Lugares (key → lat, lon; null = the photo has none). */
    fun places(): Map<String, Pair<Double, Double>?> = emptyMap()
    /** What «Duplicadas y parecidas» read so far, and the groups among [media]. Nothing is read now. */
    suspend fun twins(media: List<Media>): Pair<Int, List<app.luma.gallery.data.Twin>> = 0 to emptyList()
    /** «Buscar por lo que se ve»: whether the add-on is there, how many of [media] it has read, and the closest to the phrase (null: no answer). */
    suspend fun seen(query: String, media: List<Media>): Triple<Boolean, Int, List<Pair<Media, Float>>?> = Triple(false, 0, null)
    /** Makes a new file (never touches the original); returns its name or folder, null if it failed. */
    suspend fun make(what: Making): String? = null
    /**
     * Leaves a question for the person ([Confirm]); false when Luma can't ask (no notifications). There is no change of what
     * exists in this interface: only the person's tap in Luma does it (`ui/AskDesk`).
     */
    fun ask(confirm: Confirm): Boolean = false
    /** Android lets files of other apps be moved or restored after asking (Android 11). */
    val canWrite: Boolean get() = true
    /** Few new files in a while, so an AI can't fill the phone. */
    fun mayCreate(): Boolean = true
    /** The text of a QR code in a photo, null when it has none. */
    suspend fun readQr(item: Media): String? = null
    /** «Encuadre sugerido» of a photo (box, score), best first. */
    suspend fun cropIdeas(item: Media, ratio: Float?): List<Pair<app.luma.gallery.edit.Box, Float>> = emptyList()
    /** «Encuadre sugerido» with its rule (thirds, centre, diagonal), best first; by default the thirds ones. */
    suspend fun cropProposals(item: Media, ratio: Float?): List<app.luma.gallery.edit.CropIdea> =
        cropIdeas(item, ratio).map { (b, s) -> app.luma.gallery.edit.CropIdea(b, s) }
    /** The photos whose original Luma kept before replacing them («Restaurar original»). */
    fun originals(): Set<String> = emptySet()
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
 * New files are made at once (named «… · Arka», few in a while). Whatever changes something the person already has is in
 * [ASKING]: it only asks, and the person confirms inside Luma. Names go out through [Veil].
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
        Tool("gallery_search_look", "Search by what is seen in the photos and videos («perro en la playa», 'birthday cake'), with the same dates and types " +
            "as gallery_search. Best first, with closeness (0.05 far, 0.13 very close): it always finds the closest, which may not be it, so say it as a guess. " +
            "Needs the add-on Búsqueda de Galería and the photos read by it (read / total). The image never leaves the phone.",
            false, schema("query" to str("What the photo shows, in Spanish or English"), "limit" to int("Max results (default 20)", 50), required = listOf("query"))),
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

    /** They change what the person already has: they only ask ([Plan]). */
    val ASKING = setOf("gallery_favorite", "gallery_album_cover", "gallery_album_set_visible", "gallery_album_reorder", "gallery_memory_remove", "gallery_copy",
        "gallery_move", "gallery_album_rename", "gallery_album_merge", "gallery_album_delete", "gallery_edit_restore")
    private const val ASKS = " It only ASKS (needs_confirmation): the person sees it in Luma and decides there; never say it is done. It answers CANNOT_ASK " +
        "when Luma's notifications are off and TOO_MANY when several wait."

    /** Lazy: the other lists are made with this object's helpers, so whichever loads first must not need the other. */
    val all: List<Tool> by lazy {
        (base + StudioTools.all + AlbumTools.all + EditTools.all).map { if (it.name in ASKING) Tool(it.name, it.description + ASKS, it.write, it.schema) else it }
    }

    fun available(access: Access) = all.filter { !it.write || access == Access.WRITE }

    suspend fun call(name: String, args: JSONObject, access: Access, data: GalleryData): JSONObject {
        val tool = all.firstOrNull { it.name == name } ?: throw ToolFailure("UNKNOWN_TOOL", "No tool called $name.")
        if (tool.write && access != Access.WRITE) throw ToolFailure("READ_ONLY", "This token is read-only.")
        val out = if (name in ASKING) ask(tool, args, data) else {
            if (tool.write && !data.mayCreate()) throw ToolFailure("TOO_MANY", "Too many new files in a few minutes. Wait, or ask the person.")
            run(name, args, data)
        }
        if ("••" in out.toString()) out.put("hidden", true).put("hidden_note", "Something that looks like a code, password or key was hidden (••••). The person sees it in Luma; do not ask for it.")
        return out
    }

    /** Works out [tool] and leaves the question; nothing changes here. */
    private suspend fun ask(tool: Tool, args: JSONObject, data: GalleryData): JSONObject {
        val names = tool.schema.getJSONObject("properties").keys().asSequence().filter(args::has).toList()
        if (names.any { n -> (args.optJSONArray(n)?.length() ?: 0) > Plan.MAX_IDS }) throw ToolFailure("INVALID_ARGUMENT", "At most ${Plan.MAX_IDS} at a time.")
        val clean = JSONObject(args, names.toTypedArray())
        if (clean.toString().length > MAX_ASK) throw ToolFailure("INVALID_ARGUMENT", "The request is too long.")
        val plan = Plan.of(tool.name, clean, data)
        val out = JSONObject().put("done", false).put("asked", !plan.empty).put("confirm_on_phone", !plan.empty).put("waiting_confirmation", if (plan.empty) 0 else plan.items.size)
        plan.album?.let { out.put("album", it) }
        if (plan.there > 0) out.put("already_there", plan.there)
        if (tool.name == "gallery_album_delete") out.put("photos_kept", true)
        if (plan.empty) return out.put("unchanged", true)
        if (!data.ask(Confirm(Confirm.id(), tool.name, clean, System.currentTimeMillis())))
            throw ToolFailure("CANNOT_ASK", "Luma cannot show notifications, so it cannot ask. The person can turn them on for Luma, or do it there.")
        return out.put("needs_confirmation", true).put("note", "Nothing changed yet. The person has a notification that opens Luma, where it is confirmed. Don't say it is done.")
    }

    private suspend fun run(name: String, args: JSONObject, data: GalleryData): JSONObject {
        val media = data.media()
        /** The same photos with the names that may leave: what is searched, filtered by album and listed. */
        val seen = Veil.all(media)
        if (StudioTools.all.any { it.name == name }) return StudioTools.call(name, args, media, seen, data)
        if (AlbumTools.all.any { it.name == name }) return AlbumTools.call(name, args, media, data)
        if (EditTools.all.any { it.name == name }) return EditTools.call(name, args, media, data)
        return when (name) {
            "gallery_search" -> {
                val query = args.optString("query").trim().take(200).ifEmpty { throw ToolFailure("INVALID_ARGUMENT", "query is required.") }
                val phrase = Phrase.parse(query)
                val found = Phrase.search(query, seen, data.favorites())
                val words = ContentSearch.tokens(phrase.words.joinToString(" "))
                JSONObject().put("query", query).put("total", found.size)
                    .put("understood", JSONObject().put("words", JSONArray(phrase.words)).put("from", phrase.from?.toString() ?: JSONObject.NULL)
                        .put("to", phrase.to?.toString() ?: JSONObject.NULL).put("type", phrase.type.name.lowercase())
                        .put("favorites", phrase.favorites).put("screenshots", phrase.screenshots))
                    .put("results", JSONArray(found.take(limit(args)).map { describe(it, data).put("matched", JSONArray(words + phrase.understood)) }))
            }
            "gallery_search_look" -> {
                val query = args.optString("query").trim().take(200).ifEmpty { throw ToolFailure("INVALID_ARGUMENT", "query is required.") }
                val phrase = Phrase.parse(query)
                if (phrase.look.isEmpty()) throw ToolFailure("INVALID_ARGUMENT", "Say what the photo shows; for dates and types alone use gallery_search.")
                val (there, read, found) = data.seen(query, seen)
                if (!there) throw ToolFailure("ADDON_MISSING", "The person has not installed the add-on Búsqueda de Galería (it is in the Tienda).")
                if (read == 0) throw ToolFailure("NOT_READY", "Nothing read yet: the person starts it in Luma, Buscar › Preparar.")
                found ?: throw ToolFailure("NO_ANSWER", "The add-on Búsqueda de Galería did not answer. Try again in a moment.")
                JSONObject().put("query", query).put("read", read).put("photos", seen.size).put("total", found.size)
                    .put("understood", JSONObject().put("look", phrase.look).put("filters", JSONArray(phrase.understood)))
                    .put("results", JSONArray(found.take(limit(args)).map { (m, near) -> describe(m, data).put("closeness", Math.round(near * 1000) / 1000.0) }))
            }
            "gallery_recent" -> list(seen, args, data, null)
            "gallery_by_date" -> {
                val from = day(args.optString("from"), "from")
                val to = args.optString("to").takeIf { it.isNotBlank() }?.let { day(it, "to") } ?: from
                if (to.isBefore(from)) throw ToolFailure("INVALID_ARGUMENT", "to is before from.")
                val zone = ZoneId.systemDefault()
                list(seen, args, data) { m -> Instant.ofEpochMilli(m.takenAt).atZone(zone).toLocalDate().let { !it.isBefore(from) && !it.isAfter(to) } }
                    .put("from", from.toString()).put("to", to.toString())
            }
            "gallery_albums" -> {
                val (pinned, more) = Library.albums(seen, data.favorites())
                JSONObject().put("albums", JSONArray((pinned + more).map { JSONObject().put("name", it.id).put("count", it.count) }))
            }
            "gallery_info" -> {
                val item = find(media, args)
                describe(item, data).put("size", item.size).put("width", item.width).put("height", item.height)
                    .apply { if (item.isVideo) put("duration", Library.duration(item.durationMs)) }
                    .apply { if (!item.isVideo) data.exif(item)?.let { put("exif", StudioTools.exif(it)) } }
            }
            else -> { // gallery_stats
                JSONObject().put("photos", media.count { !it.isVideo }).put("videos", media.count { it.isVideo })
                    .put("albums", Library.albums(media, data.favorites()).second.size)
                    .put("favorites", data.favorites().let { f -> media.count { it.key in f } })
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

    /** A question's arguments are kept until it is answered. */
    private const val MAX_ASK = 20_000

    fun describe(item: Media, data: GalleryData) = Veil.of(item).let { item -> JSONObject().put("id", item.key).put("name", item.name)
        .put("type", if (item.isVideo) "video" else "photo").put("taken", Instant.ofEpochMilli(item.takenAt).toString())
        .put("album", item.folder).put("favorite", item.key in data.favorites()) }
}
