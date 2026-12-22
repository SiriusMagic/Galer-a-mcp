package app.luma.gallery.mcp

import app.luma.gallery.data.Media
import app.luma.gallery.edit.AdjustKind
import app.luma.gallery.edit.Aspect
import app.luma.gallery.edit.Bokeh
import app.luma.gallery.edit.EditOps
import app.luma.gallery.edit.EditRules
import app.luma.gallery.edit.Filter
import app.luma.gallery.edit.MosaicStyle
import app.luma.gallery.edit.TextTemplate
import app.luma.gallery.mcp.GalleryTools.Tool
import app.luma.gallery.mcp.GalleryTools.describe
import app.luma.gallery.mcp.GalleryTools.schema
import app.luma.gallery.mcp.GalleryTools.str
import org.json.JSONArray
import org.json.JSONObject

/**
 * The editor's tools of Luma 1.1: what gallery_edit_apply accepts, a look at a photo in numbers, and the originals
 * Luma kept before replacing a photo. Restoring one only asks: the person confirms on the phone (Android's write
 * request) before anything is written. None replaces or deletes a photo by itself.
 */
object EditTools {
    private val ID = "id" to str("Photo id (e.g. i1234)")

    val all = listOf(
        Tool("gallery_edit_options", "Everything gallery_edit_apply accepts: ops, «Ajustes» keys with their ranges, filters, " +
            "crop shapes, mosaic styles, text templates, f-numbers for blur_background and the straighten limit.", false, schema()),
        Tool("gallery_edit_analyze", "Looks at a photo on the phone and answers in numbers only (the picture never leaves): mean light, " +
            "clipped shadows and highlights, contrast, colour cast, what auto_adjust would do, faces found by Android, and hints " +
            "(dark, bright, low_contrast, color_cast, portrait…).", false, schema(ID, required = listOf("id"))),
        Tool("gallery_edit_originals", "Photos whose original Luma kept before an edit replaced them (they can be restored).", false, schema()),
        Tool("gallery_edit_restore", "Asks to put back the original of a photo that an edit replaced. Nothing is written until the person " +
            "confirms on the phone (Android asks); the answer says it is waiting.", true, schema(ID, required = listOf("id"))),
    )

    suspend fun call(name: String, args: JSONObject, media: List<Media>, data: GalleryData): JSONObject = when (name) {
        "gallery_edit_options" -> JSONObject()
            .put("ops", JSONArray(EditOps.NAMES.split(", ")))
            .put("adjust", JSONObject().apply { AdjustKind.entries.forEach { put(it.key, JSONArray(listOf(it.min, 1f))) } })
            .put("filters", JSONArray(Filter.entries.map { it.name.lowercase() }))
            .put("aspects", JSONArray(Aspect.entries.map { it.name.lowercase() }))
            .put("mosaic_styles", JSONArray(MosaicStyle.entries.map { it.key }))
            .put("text_templates", JSONArray(TextTemplate.entries.map { it.key }))
            .put("f_numbers", JSONArray(Bokeh.F_STOPS))
            .put("straighten_max_degrees", EditRules.MAX_STRAIGHTEN)
            .put("saves", "a new copy; the original is never replaced by these tools")
        "gallery_edit_analyze" -> {
            val item = StudioTools.photo(media, args)
            val look = data.analyze(item) ?: throw ToolFailure("FAILED", "The photo could not be read on the phone.")
            val m = look.auto
            JSONObject().put("id", item.key).put("width", look.width).put("height", look.height)
                .put("mean_light", look.meanLuma).put("contrast", look.contrast)
                .put("clipped_shadows", round(look.darkClip)).put("clipped_highlights", round(look.brightClip))
                .put("color_cast", JSONObject().put("red", round(look.cast.first)).put("green", round(look.cast.second)).put("blue", round(look.cast.third)))
                .put("auto_adjust", JSONObject().put("gain", JSONArray(listOf(round(m[0]), round(m[6]), round(m[12]))))
                    .put("offset", JSONArray(listOf(round(m[4]), round(m[9]), round(m[14])))))
                .put("faces", JSONArray(look.faces.map { f ->
                    JSONObject().put("x", round(f.x / look.width)).put("y", round(f.y / look.height)).put("eyes", round(f.eyes / look.width))
                }))
                .put("hints", JSONArray(look.hints))
        }
        "gallery_edit_originals" -> {
            val kept = data.originals()
            val items = media.filter { it.key in kept }
            JSONObject().put("total", items.size).put("results", JSONArray(items.map { describe(it, data) }))
        }
        else -> { // gallery_edit_restore
            val item = StudioTools.photo(media, args)
            if (item.key !in data.originals() || !data.askRestore(item)) throw ToolFailure("NO_ORIGINAL", "Luma kept no original of that photo.")
            JSONObject().put("id", item.key).put("waiting_for_confirmation", true)
                .put("confirm_on_phone", "Android asks the person before the original is written back.")
        }
    }

    private fun round(v: Float) = Math.round(v * 1000) / 1000.0
}
