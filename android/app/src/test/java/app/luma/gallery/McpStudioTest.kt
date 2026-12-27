package app.luma.gallery

import android.net.Uri
import app.luma.gallery.data.AlbumPrefs
import app.luma.gallery.data.AlbumSort
import app.luma.gallery.data.ExifFacts
import app.luma.gallery.data.Media
import app.luma.gallery.mcp.Access
import app.luma.gallery.mcp.GalleryData
import app.luma.gallery.mcp.McpHandler
import app.luma.gallery.mcp.Making
import app.luma.gallery.mcp.Token
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The MCP tools of Luma 1.0: each one listed, a good call and its errors. Files are "made" by a fake. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class McpStudioTest {
    private fun m(id: Long, name: String, folder: String, taken: Long, video: Boolean = false, expires: Long = 0) =
        Media(id, Uri.parse("content://media/$id"), name, folder, taken / 1000, video, durationMs = if (video) 8000 else 0, takenAt = taken, expiresAt = expires)
    private val burst = (0..2).map { m(it + 1L, "IMG_$it.jpg", "Camera", 1_700_000_000_000 + it * 300L) }
    private val trip = m(10, "playa.jpg", "Viajes", 1_600_000_000_000)
    private val clip = m(11, "clip.mp4", "Camera", 1_650_000_000_000, video = true)
    private val gone = m(12, "old.jpg", "Camera", 1_500_000_000_000, expires = System.currentTimeMillis() / 1000 + 5 * 86_400)
    private val data = object : GalleryData {
        var prefs = AlbumPrefs()
        val made = ArrayList<Making>()
        override suspend fun media() = burst + trip + clip
        override fun favorites() = emptySet<String>()
        override suspend fun trash() = listOf(gone)
        override fun albumPrefs() = prefs
        override fun ask(confirm: app.luma.gallery.mcp.Confirm): Boolean { last = confirm; return true }
        var last: app.luma.gallery.mcp.Confirm? = null
        override suspend fun exif(item: Media) = ExifFacts(make = "Acme", model = "Acme X1", aperture = 1.8, exposure = 0.01, iso = 100, latitude = -0.2, longitude = -78.5)
        override fun places() = mapOf(trip.key to (-0.2 to -78.5), burst[0].key to null)
        override suspend fun twins(media: List<Media>) = 3 to listOf(app.luma.gallery.data.Twin("e1", listOf(burst[0], trip), true), app.luma.gallery.data.Twin("s1", burst.take(2), false))
        var addon: Triple<Boolean, Int, List<Pair<Media, Float>>?> = Triple(false, 0, null)
        override suspend fun seen(query: String, media: List<Media>) = addon
        override suspend fun make(what: Making): String? { made += what; return if (what is Making.MotionVideo) null else "Luma" }
    }
    private val writer = Token("lum_" + "w".repeat(40), Access.WRITE)
    private val reader = Token("lum_" + "r".repeat(40), Access.READ)
    private val handler = McpHandler({ listOf(writer, reader) }, data, "1.0.0")

    private fun call(name: String, args: JSONObject = JSONObject(), token: Token = writer): JSONObject = runBlocking {
        val body = JSONObject().put("jsonrpc", "2.0").put("id", 1).put("method", "tools/call").put("params", JSONObject().put("name", name).put("arguments", args))
        JSONObject(handler.handle("POST", "/mcp", mapOf("Authorization" to "Bearer ${token.secret}"), emptyMap(), body.toString()).body).getJSONObject("result")
    }
    private fun ok(name: String, args: JSONObject = JSONObject()) = call(name, args).also { assertFalse(it.toString(), it.optBoolean("isError")) }.getJSONObject("structuredContent")
    private fun code(name: String, args: JSONObject, token: Token = writer) = call(name, args, token).getJSONObject("structuredContent").getJSONObject("error").getString("code")

    @Test fun everyNewToolIsListedAndWritesNeedAWriteToken() {
        val listed = runBlocking { JSONObject(handler.handle("POST", "/mcp", mapOf("Authorization" to "Bearer ${reader.secret}"), emptyMap(),
            """{"jsonrpc":"2.0","id":1,"method":"tools/list"}""").body) }.getJSONObject("result").getJSONArray("tools").toString()
        listOf("gallery_bursts", "gallery_burst_keep", "gallery_duplicates", "gallery_year_cover", "gallery_places", "gallery_trash", "gallery_memories",
            "gallery_filters", "gallery_slideshow").forEach { assertTrue(it, listed.contains("\"$it\"")) }
        assertFalse(listed.contains("gallery_collage"))
        assertEquals("READ_ONLY", code("gallery_collage", JSONObject().put("ids", JSONArray(listOf("i1", "i2"))), reader))
    }

    @Test fun burstsAndKeepPlanDeleteNothing() {
        val b = ok("gallery_bursts").getJSONArray("bursts").getJSONObject(0)
        assertEquals(3, b.getInt("count"))
        val plan = ok("gallery_burst_keep", JSONObject().put("burst", b.getString("id")).put("keep", JSONArray(listOf("i2"))))
        assertEquals(listOf("i1", "i3"), (0 until 2).map { plan.getJSONArray("would_trash").getString(it) })
        assertEquals("INVALID_ARGUMENT", code("gallery_burst_keep", JSONObject().put("burst", b.getString("id")).put("keep", JSONArray())))
        assertEquals("NOT_FOUND", code("gallery_burst_keep", JSONObject().put("burst", "nope").put("keep", JSONArray(listOf("i1")))))
    }

    @Test fun searchByLookSaysWhatIsMissingAndNeverTheImage() {
        val q = JSONObject().put("query", "playa con palmeras")
        assertEquals("ADDON_MISSING", code("gallery_search_look", q))
        data.addon = Triple(true, 0, null); assertEquals("NOT_READY", code("gallery_search_look", q))
        data.addon = Triple(true, 4, null); assertEquals("NO_ANSWER", code("gallery_search_look", q))
        assertEquals("INVALID_ARGUMENT", code("gallery_search_look", JSONObject().put("query", "videos de marzo")))
        data.addon = Triple(true, 4, listOf(trip to .1234f, clip to .08f))
        val r = ok("gallery_search_look", q.put("limit", 1))
        assertEquals(2, r.getInt("total")); assertEquals(4, r.getInt("read")); assertEquals("playa con palmeras", r.getJSONObject("understood").getString("look"))
        val one = r.getJSONArray("results").getJSONObject(0)
        assertEquals("i10", one.getString("id")); assertEquals(.123, one.getDouble("closeness"), 1e-6)
        assertEquals(setOf("id", "name", "type", "taken", "album", "favorite", "closeness"), one.keys().asSequence().toSet())
    }

    @Test fun duplicatesOnlySayWhatTheSearchFound() {
        val r = ok("gallery_duplicates", JSONObject().put("limit", 1))
        assertEquals(3, r.getInt("photos_read")); assertEquals(4, r.getInt("photos")); assertEquals(2, r.getInt("total")); assertEquals(1, r.getJSONArray("groups").length())
        val g = r.getJSONArray("groups").getJSONObject(0)
        assertTrue(g.getBoolean("same")); assertEquals("i1", g.getString("best")); assertEquals("""["i1","i10"]""", g.getJSONArray("ids").toString())
        assertFalse("names and albums stay out", r.toString().contains("playa") || r.toString().contains("Viajes"))
    }

    /** The tool only asks: nothing changes until the person says yes, which writes what its plan says. */
    private fun accept(name: String, args: JSONObject) {
        val before = data.prefs; val r = ok(name, args)
        assertTrue(r.getBoolean("needs_confirmation")); assertFalse(r.getBoolean("done")); assertEquals(before, data.prefs)
        data.prefs = (runBlocking { app.luma.gallery.mcp.Plan.of(name, data.last!!.args, data) }.change as app.luma.gallery.mcp.Change.Albums).after
    }

    @Test fun coversOrderAndOthersAreSaved() {
        assertEquals(2, ok("gallery_year_cover").getJSONArray("years").length().coerceAtMost(2))
        accept("gallery_album_cover", JSONObject().put("album", "Viajes").put("photo", "i10"))
        assertEquals("i10", data.prefs.covers["Viajes"])
        accept("gallery_album_cover", JSONObject().put("album", "Viajes"))
        assertFalse("Viajes" in data.prefs.covers)
        assertEquals("NOT_FOUND", code("gallery_album_cover", JSONObject().put("album", "Nada")))
        accept("gallery_album_set_visible", JSONObject().put("album", "Viajes").put("visible", false))
        assertTrue("Viajes" in data.prefs.others)
        accept("gallery_album_reorder", JSONObject().put("sort", "custom").put("order", JSONArray(listOf("Viajes"))))
        assertEquals(AlbumSort.CUSTOM, data.prefs.sort)
        assertEquals("INVALID_ARGUMENT", code("gallery_album_reorder", JSONObject().put("sort", "custom")))
    }

    @Test fun placesTrashMemoriesInfoAndSlideshow() {
        val places = ok("gallery_places")
        assertEquals(2, places.getInt("photos_read")); assertEquals(1, places.getInt("total"))
        assertEquals(5, ok("gallery_trash").getJSONArray("results").getJSONObject(0).getInt("days_left"))
        assertTrue(ok("gallery_memories").has("memories"))
        val exif = ok("gallery_info", JSONObject().put("id", "i10")).getJSONObject("exif")
        assertEquals("Acme X1", exif.getString("camera")); assertEquals("f/1.8", exif.getString("aperture")); assertEquals("1/100 s", exif.getString("exposure"))
        val show = ok("gallery_slideshow", JSONObject().put("seconds", 4))
        assertEquals(4, show.getInt("photos")); assertEquals(16_000, show.getInt("total_ms"))
        assertTrue(ok("gallery_filters").getJSONArray("filters").toString().contains("amber"))
    }

    @Test fun makingNewFilesChecksEverythingFirst() {
        ok("gallery_edit_apply", JSONObject().put("id", "i10").put("ops", JSONArray().put(JSONObject().put("op", "filter").put("name", "mint"))))
        assertEquals("INVALID_ARGUMENT", code("gallery_edit_apply", JSONObject().put("id", "i10").put("ops", JSONArray().put(JSONObject().put("op", "melt")))))
        assertEquals("INVALID_ARGUMENT", code("gallery_edit_apply", JSONObject().put("id", "v11").put("ops", JSONArray().put(JSONObject().put("op", "enhance")))))
        assertEquals("grid4", ok("gallery_collage", JSONObject().put("ids", JSONArray(listOf("i1", "i2", "i3", "i10")))).getString("layout"))
        assertEquals("INVALID_ARGUMENT", code("gallery_collage", JSONObject().put("ids", JSONArray(listOf("i1")))))
        assertEquals("INVALID_ARGUMENT", code("gallery_collage", JSONObject().put("ids", JSONArray(listOf("i1", "i2"))).put("layout", "grid9")))
        assertEquals("NOT_FOUND", code("gallery_collage", JSONObject().put("ids", JSONArray(listOf("i1", "v11")))))
        ok("gallery_export_gif", JSONObject().put("id", "v11").put("start_ms", 1000).put("end_ms", 60_000))
        assertEquals(6000L, (data.made.last() as Making.Gif).endMs)
        assertEquals("INVALID_ARGUMENT", code("gallery_export_gif", JSONObject().put("id", "i10")))
        ok("gallery_video_trim", JSONObject().put("id", "v11").put("start_ms", 0).put("end_ms", 3000))
        assertEquals("INVALID_ARGUMENT", code("gallery_video_trim", JSONObject().put("id", "v11").put("start_ms", 3000).put("end_ms", 1000)))
        ok("gallery_scan_document", JSONObject().put("ids", JSONArray(listOf("i10"))).put("pdf", true))
        assertTrue((data.made.last() as Making.Scan).pdf)
        assertEquals("INVALID_ARGUMENT", code("gallery_scan_document", JSONObject().put("ids", JSONArray(listOf("i10"))).put("mode", "sepia")))
        assertEquals("NO_MOTION_VIDEO", code("gallery_motion_video", JSONObject().put("id", "i10")))
    }

    @Test fun searchUnderstandsAPhrase() {
        val found = ok("gallery_search", JSONObject().put("query", "videos de Camera"))
        assertEquals(1, found.getInt("total")); assertEquals("v11", found.getJSONArray("results").getJSONObject(0).getString("id"))
        assertEquals("video", found.getJSONObject("understood").getString("type"))
    }
}
