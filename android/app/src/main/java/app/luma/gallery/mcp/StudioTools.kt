package app.luma.gallery.mcp

import app.luma.gallery.data.AlbumRules
import app.luma.gallery.data.AlbumSort
import app.luma.gallery.data.Bursts
import app.luma.gallery.data.ExifFacts
import app.luma.gallery.data.ExifText
import app.luma.gallery.data.Library
import app.luma.gallery.data.Media
import app.luma.gallery.data.Memories
import app.luma.gallery.data.Places
import app.luma.gallery.data.SlideAspect
import app.luma.gallery.data.SlideTheme
import app.luma.gallery.data.Slideshow
import app.luma.gallery.data.Transition
import app.luma.gallery.edit.CollageLayout
import app.luma.gallery.edit.Collages
import app.luma.gallery.edit.EditOps
import app.luma.gallery.edit.AdjustKind
import app.luma.gallery.edit.Filter
import app.luma.gallery.edit.MosaicStyle
import app.luma.gallery.edit.TextTemplate
import app.luma.gallery.edit.Gif
import app.luma.gallery.edit.ScanMode
import app.luma.gallery.mcp.GalleryTools.Tool
import app.luma.gallery.mcp.GalleryTools.describe
import app.luma.gallery.mcp.GalleryTools.find
import app.luma.gallery.mcp.GalleryTools.int
import app.luma.gallery.mcp.GalleryTools.limit
import app.luma.gallery.mcp.GalleryTools.schema
import app.luma.gallery.mcp.GalleryTools.str
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant

/**
 * The tools of Luma 1.0: bursts, year and album covers, album order and «Otros», places, the trash, memories,
 * filters and edits, collage, GIF, video cuts, scans, motion photos and the presentation. They read, make a NEW file,
 * or (WRITE) change Luma's own album settings: covers, order and «Otros». None moves, replaces or deletes a photo here;
 * moving waits for the person on the phone ([AlbumTools]).
 */
object StudioTools {
    private fun arr(d: String, item: JSONObject = JSONObject().put("type", "string")) = JSONObject().put("type", "array").put("items", item).put("description", d)
    private fun enumOf(d: String, values: List<String>) = JSONObject().put("type", "string").put("enum", JSONArray(values)).put("description", d)
    private fun num(d: String) = JSONObject().put("type", "number").put("description", d)
    private fun bool(d: String) = JSONObject().put("type", "boolean").put("description", d)
    private val ID = "id" to str("Photo or video id (e.g. i1234)")

    val all = listOf(
        Tool("gallery_bursts", "Groups of burst photos (shot one right after another in the same folder, or named BURST by the camera).", false,
            schema("limit" to int("Max groups (default 20)", 50))),
        Tool("gallery_burst_keep", "Works out what 'keep only these' would send to the trash for one burst. It deletes nothing: " +
            "the person confirms on the phone (Álbumes › Ráfagas).", false,
            schema("burst" to str("Burst id from gallery_bursts"), "keep" to arr("Ids to keep (at least one)"), required = listOf("burst", "keep"))),
        Tool("gallery_year_cover", "One cover photo per year (the one picked by the person, else a favorite, else the sharpest), with counts.", false, schema()),
        Tool("gallery_album_cover", "Sets the cover of an album (its id from gallery_albums) or of a year ('year:2024'); omit photo to go back to automatic.", true,
            schema("album" to str("Album id or year:YYYY"), "photo" to str("Photo id; omit to reset"), required = listOf("album"))),
        Tool("gallery_album_set_visible", "Moves a folder album to «Otros» (out of the main list, nothing deleted) or back.", true,
            schema("album" to str("Folder album id"), "visible" to bool("false = send to Otros"), required = listOf("album", "visible"))),
        Tool("gallery_album_reorder", "How «Más álbumes» is ordered: count, name, newest, oldest, or custom with the given order.", true,
            schema("sort" to enumOf("Order", AlbumSort.entries.map { it.name.lowercase() }), "order" to arr("Album ids for custom, first to last"), required = listOf("sort"))),
        Tool("gallery_places", "Places from the photos' own GPS (squares of 0.1°, about 11 km; no names: that would need internet). " +
            "Only photos already read in Álbumes › Lugares on the phone.", false, schema("limit" to int("Max places (default 20)", 50))),
        Tool("gallery_trash", "What is in «Eliminado recientemente» and how many days each has before Android deletes it for good.", false,
            schema("limit" to int("Max results (default 20)", 50))),
        Tool("gallery_memories", "The memories Luma builds: on this day, months, seasons and weekends with many photos.", false, schema()),
        Tool("gallery_filters", "The editor's filters (for gallery_edit_apply) and the collage layouts.", false, schema()),
        Tool("gallery_edit_apply", "Saves an edited COPY of a photo next to it (the original is never replaced or deleted). " +
            "ops, in order: {op:filter,name,strength 0..1}, {op:adjust, any of ${AdjustKind.entries.joinToString { it.key }} " +
            "(auto, denoise, clarity, sharpness, vignette 0..1; the rest -1..1)}, {op:auto_adjust,strength} (auto levels and white balance), " +
            "{op:rotate,turns}, {op:flip}, {op:straighten,degrees -45..45}, {op:crop,left,top,right,bottom (0..1)}, " +
            "{op:watermark,content:stamp|date|custom,place,text,with_place}, {op:enhance}, {op:sharpen}, " +
            "{op:erase_mask,boxes:[{left,top,right,bottom}],polygons:[[{x,y}...]]} (rebuilt from the surroundings by fast marching, no AI model), " +
            "{op:blur_background,f_number 1..16,x,y} (subject = faces found by Android, else an oval at x,y), " +
            "{op:mosaic,boxes,style:${MosaicStyle.entries.joinToString("|") { it.key }},color:#RRGGBB}, " +
            "{op:text,text,x,y,size,color,bold,italic,shadow,template:${TextTemplate.entries.joinToString("|") { it.key }}}, " +
            "{op:upscale} (×2, smooth scaling), {op:expand,ratio:'1:1'|'4:5'|'9:16'|'16:9'|'more'} (bigger canvas, borders mirrored). " +
            "gallery_edit_options lists every name and range.", true,
            schema(ID, "ops" to arr("Steps", JSONObject().put("type", "object")), required = listOf("id", "ops"))),
        Tool("gallery_collage", "Makes a new collage image (album Collages) from 2–9 photos in a layout from gallery_filters.", true,
            schema("ids" to arr("Photo ids, in order"), "layout" to str("Layout name; default the first that fits"), required = listOf("ids"))),
        Tool("gallery_export_gif", "Makes a looping GIF (up to 5 s, 10 fps) from part of a video, saved in Pictures/GIF.", true,
            schema(ID, "start_ms" to num("Start (default 0)"), "end_ms" to num("End (default start + 5000)"), required = listOf("id"))),
        Tool("gallery_video_trim", "Saves the part start..end of a video as a new MP4 (Movies/Luma), without re-encoding.", true,
            schema(ID, "start_ms" to num("Start"), "end_ms" to num("End"), required = listOf("id", "start_ms", "end_ms"))),
        Tool("gallery_scan_document", "Scans photos of documents: finds the page, straightens it and cleans it; JPEGs in Escaneos or one PDF.", true,
            schema("ids" to arr("Photo ids, one page each"), "mode" to enumOf("Default document", listOf("color", "document", "black_white")),
                "pdf" to bool("One PDF with all pages"), required = listOf("ids"))),
        Tool("gallery_motion_video", "Saves the short video kept inside a motion photo as an MP4, if it has one.", true, schema(ID, required = listOf("id"))),
        Tool("gallery_slideshow", "The presentation plan of an album or memory: photos in order, seconds each, total length.", false,
            schema("album" to str("Album id (default all)"), "memory" to str("Memory id from gallery_memories"),
                "seconds" to JSONObject().put("type", "integer").put("minimum", Slideshow.MIN_SECONDS).put("maximum", Slideshow.MAX_SECONDS),
                "theme" to enumOf("Default classic", SlideTheme.entries.map { it.name.lowercase() }),
                "aspect" to enumOf("Default full (whole screen)", SlideAspect.entries.map { it.name.lowercase() }))),
    )

    suspend fun call(name: String, args: JSONObject, media: List<Media>, data: GalleryData): JSONObject = when (name) {
        "gallery_bursts" -> {
            val bursts = Bursts.find(media, data.keptBursts())
            JSONObject().put("total", bursts.size).put("bursts", JSONArray(bursts.take(limit(args)).map { b ->
                JSONObject().put("id", b.id).put("count", b.items.size).put("cover", b.cover.key).put("taken", Instant.ofEpochMilli(b.items.first().takenAt).toString())
                    .put("album", b.cover.folder).put("ids", JSONArray(b.items.map { it.key }))
            }))
        }
        "gallery_burst_keep" -> {
            val burst = Bursts.find(media, data.keptBursts()).firstOrNull { it.id == args.optString("burst") } ?: throw ToolFailure("NOT_FOUND", "No burst with that id.")
            val keep = strings(args, "keep").toSet()
            val remove = Bursts.toRemove(burst, keep) ?: throw ToolFailure("INVALID_ARGUMENT", "keep must name at least one photo of this burst, and only them.")
            JSONObject().put("burst", burst.id).put("keep", JSONArray(keep.toList())).put("would_trash", JSONArray(remove.map { it.key }))
                .put("confirm_on_phone", "Álbumes › Ráfagas")
        }
        "gallery_year_cover" -> JSONObject().put("years", JSONArray(AlbumRules.years(media, data.favorites(), data.albumPrefs().covers).map {
            JSONObject().put("year", it.year).put("count", it.count).put("cover", describe(it.cover, data))
        }))
        "gallery_album_cover" -> {
            val album = args.optString("album").trim().ifEmpty { throw ToolFailure("INVALID_ARGUMENT", "album is required.") }
            val (pinned, more) = Library.albums(media, data.favorites())
            if (!album.startsWith("year:") && (pinned + more).none { it.id == album }) throw ToolFailure("NOT_FOUND", "No album $album.")
            val photo = args.optString("photo").takeIf { it.isNotBlank() }?.let { find(media, args, "photo") }
            val prefs = data.albumPrefs()
            data.setAlbumPrefs(prefs.copy(covers = if (photo == null) prefs.covers - album else prefs.covers + (album to photo.key)))
            JSONObject().put("album", album).put("cover", photo?.key ?: "automatic")
        }
        "gallery_album_set_visible" -> {
            val album = args.optString("album")
            if (Library.albums(media, data.favorites()).second.none { it.id == album }) throw ToolFailure("NOT_FOUND", "No folder album $album.")
            if (!args.has("visible")) throw ToolFailure("INVALID_ARGUMENT", "visible (true/false) is required.")
            data.setAlbumPrefs(AlbumRules.setOthers(data.albumPrefs(), album, !args.getBoolean("visible")))
            JSONObject().put("album", album).put("in_others", !args.getBoolean("visible"))
        }
        "gallery_album_reorder" -> {
            val sort = runCatching { AlbumSort.valueOf(args.optString("sort").uppercase()) }.getOrElse { throw ToolFailure("INVALID_ARGUMENT", "sort is count, name, newest, oldest or custom.") }
            val order = strings(args, "order")
            if (sort == AlbumSort.CUSTOM && order.isEmpty()) throw ToolFailure("INVALID_ARGUMENT", "custom needs order.")
            data.setAlbumPrefs(data.albumPrefs().copy(sort = sort, order = if (sort == AlbumSort.CUSTOM) order else data.albumPrefs().order))
            JSONObject().put("sort", sort.name.lowercase()).put("order", JSONArray(order))
        }
        "gallery_places" -> {
            val found = data.places()
            val places = Places.group(media, found.filterValues { it != null }.mapValues { it.value!! })
            JSONObject().put("photos_read", found.size).put("total", places.size).put("places", JSONArray(places.take(limit(args)).map { p ->
                JSONObject().put("id", p.id).put("latitude", p.latitude).put("longitude", p.longitude).put("label", ExifText.coordinates(p.latitude, p.longitude, digits = 2))
                    .put("count", p.items.size).put("ids", JSONArray(p.items.take(10).map { it.key }))
            }))
        }
        "gallery_trash" -> {
            val trash = data.trash()
            JSONObject().put("total", trash.size).put("results", JSONArray(trash.take(limit(args)).map { describe(it, data).put("days_left", Library.daysLeft(it)) }))
        }
        "gallery_memories" -> JSONObject().put("memories", JSONArray(memories(media, data).map { m ->
            JSONObject().put("id", m.id).put("kind", m.kind.name.lowercase()).put("year", m.year).put("month", m.month).put("count", m.items.size).put("cover", m.cover.key)
        }))
        "gallery_filters" -> JSONObject().put("filters", JSONArray(Filter.entries.map { it.name.lowercase() }))
            .put("layouts", JSONArray(CollageLayout.entries.map { JSONObject().put("name", it.name.lowercase()).put("photos", it.count) }))
            .put("gif_max_ms", Gif.MAX_MS)
        "gallery_edit_apply" -> {
            val item = photo(media, args)
            val ops = runCatching { EditOps.parse(args.optJSONArray("ops")) }.getOrElse { throw ToolFailure("INVALID_ARGUMENT", it.message ?: "Bad ops.") }
            made(data.make(Making.Edit(item, ops)))
        }
        "gallery_collage" -> {
            val items = strings(args, "ids").map { id -> media.firstOrNull { it.key == id && !it.isVideo } ?: throw ToolFailure("NOT_FOUND", "No photo $id.") }
            if (items.size !in Collages.MIN..Collages.MAX) throw ToolFailure("INVALID_ARGUMENT", "A collage takes ${Collages.MIN} to ${Collages.MAX} photos.")
            val fits = Collages.layoutsFor(items.size)
            val layout = args.optString("layout").takeIf { it.isNotBlank() }?.let { n -> fits.firstOrNull { it.name.equals(n, true) }
                ?: throw ToolFailure("INVALID_ARGUMENT", "Layout $n does not take ${items.size} photos: ${fits.joinToString { it.name.lowercase() }}.") } ?: fits.first()
            made(data.make(Making.Collage(items, layout))).put("layout", layout.name.lowercase())
        }
        "gallery_export_gif" -> {
            val item = video(media, args)
            val start = args.optLong("start_ms", 0).coerceAtLeast(0)
            val end = args.optLong("end_ms", start + Gif.MAX_MS)
            if (end <= start) throw ToolFailure("INVALID_ARGUMENT", "end_ms must be after start_ms.")
            made(data.make(Making.Gif(item, start, minOf(end, start + Gif.MAX_MS))))
        }
        "gallery_video_trim" -> {
            val item = video(media, args)
            val start = args.optLong("start_ms", -1); val end = args.optLong("end_ms", -1)
            if (start < 0 || end <= start) throw ToolFailure("INVALID_ARGUMENT", "start_ms and end_ms are needed, end after start.")
            made(data.make(Making.Trim(item, start, end)))
        }
        "gallery_scan_document" -> {
            val items = strings(args, "ids").map { id -> media.firstOrNull { it.key == id && !it.isVideo } ?: throw ToolFailure("NOT_FOUND", "No photo $id.") }
            if (items.isEmpty() || items.size > 20) throw ToolFailure("INVALID_ARGUMENT", "ids takes 1 to 20 photos.")
            val mode = runCatching { ScanMode.valueOf(args.optString("mode", "document").uppercase()) }.getOrElse { throw ToolFailure("INVALID_ARGUMENT", "mode is color, document or black_white.") }
            made(data.make(Making.Scan(items, mode, args.optBoolean("pdf", false))))
        }
        "gallery_motion_video" -> made(data.make(Making.MotionVideo(photo(media, args))), "NO_MOTION_VIDEO", "That photo has no video inside.")
        else -> { // gallery_slideshow
            val memory = args.optString("memory").takeIf { it.isNotBlank() }
            val items = if (memory != null) memories(media, data).firstOrNull { it.id == memory }?.items ?: throw ToolFailure("NOT_FOUND", "No memory $memory.")
                else Library.filter(media, data.favorites(), args.optString("album").takeIf { it.isNotBlank() })
            val theme = runCatching { SlideTheme.valueOf(args.optString("theme", "classic").uppercase()) }.getOrElse { throw ToolFailure("INVALID_ARGUMENT", "theme is classic, light or film.") }
            val aspect = runCatching { SlideAspect.valueOf(args.optString("aspect", "full").uppercase()) }.getOrElse { throw ToolFailure("INVALID_ARGUMENT", "aspect is full, wide (16:9), tall (9:16) or square (1:1).") }
            val plan = Slideshow.plan(items, args.optInt("seconds", 3), Transition.KEN_BURNS).copy(theme = theme, aspect = aspect)
            JSONObject().put("photos", plan.items.size).put("seconds_each", plan.seconds).put("total_ms", Slideshow.totalMs(plan))
                .put("theme", theme.name.lowercase()).put("aspect", aspect.name.lowercase())
                .put("ids", JSONArray(plan.items.take(200).map { it.key })).put("play_on_phone", "Presentación")
        }
    }

    /** The memories as the person sees them (photos taken out of one stay out). */
    private fun memories(media: List<Media>, data: GalleryData) = Memories.without(Memories.build(media), data.albumPrefs().memoryOut)

    fun exif(e: ExifFacts): JSONObject = JSONObject().apply {
        e.camera?.let { put("camera", it) }
        e.aperture?.let { put("aperture", ExifText.aperture(it)) }
        e.exposure?.let { put("exposure", ExifText.exposure(it)) }
        e.iso?.let { put("iso", it) }
        e.focal?.let { put("focal", ExifText.focal(it, e.focal35)) }
        e.flash?.let { put("flash", ExifText.flash(it).name.lowercase()) }
        e.whiteBalance?.let { put("white_balance", if (it == 0) "auto" else "manual") }
        if (e.hasLocation) put("latitude", e.latitude).put("longitude", e.longitude)
    }

    fun strings(args: JSONObject, key: String): List<String> =
        args.optJSONArray(key)?.let { a -> (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() } }.orEmpty()

    fun photo(media: List<Media>, args: JSONObject) = find(media, args).also { if (it.isVideo) throw ToolFailure("INVALID_ARGUMENT", "That is a video, not a photo.") }
    private fun video(media: List<Media>, args: JSONObject) = find(media, args).also { if (!it.isVideo) throw ToolFailure("INVALID_ARGUMENT", "That is a photo, not a video.") }

    fun made(result: String?, code: String = "FAILED", message: String = "It could not be made on the phone.") =
        JSONObject().put("saved", result ?: throw ToolFailure(code, message))
}
