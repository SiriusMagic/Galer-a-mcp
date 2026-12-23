package app.luma.gallery

import android.net.Uri
import app.luma.gallery.data.AlbumPrefs
import app.luma.gallery.data.Media
import app.luma.gallery.mcp.Change
import app.luma.gallery.mcp.Confirm
import app.luma.gallery.mcp.Plan
import app.luma.gallery.edit.Box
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

/** Copy, move, rename, merge, remove an album, PDF, memories, crops, QR, motion off and stats: what reaches the phone. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class McpAlbumToolsTest {
    private val day = 86_400_000L
    private val now = System.currentTimeMillis()
    private fun m(id: Long, name: String, folder: String, taken: Long, video: Boolean = false, size: Long = 100) =
        Media(id, Uri.parse("content://media/$id"), name, folder, taken / 1000, video, size = size, takenAt = taken)
    private val trip = (1L..2L).map { m(it, "playa$it.jpg", "Viajes", now - 30 * day - it) }
    private val fam = m(3, "f.jpg", "Familia", now - 40 * day)
    private val copyInFam = m(4, "playa1.jpg", "Familia", now - 41 * day)   // same name and size as trip[0]
    private val clip = m(5, "clip.mp4", "Camera", now - day, video = true)
    // Same day one and two years ago: an «on this day» memory with two photos.
    private val old = listOf(m(6, "a.jpg", "Camera", now - 365 * day), m(7, "b.jpg", "Camera", now - 366 * day + 3600_000))
    private val data = object : GalleryData {
        var prefs = AlbumPrefs()
        val made = ArrayList<Making>()
        val asked = ArrayList<Confirm>()
        override suspend fun media() = trip + fam + copyInFam + clip + old
        override fun favorites() = setOf("i3")
        override fun albumPrefs() = prefs
        override suspend fun make(what: Making): String? { made += what; return if (what is Making.Still) null else "Luma" }
        override fun ask(confirm: Confirm) = asked.add(confirm)
        override suspend fun readQr(item: Media) = if (item.key == "i1") "https://example.org/menu" else null
        override suspend fun cropIdeas(item: Media, ratio: Float?) = listOf(Box(0.1f, 0.1f, 0.7f, 0.7f) to 0.81f)
    }
    private val writer = Token("lum_" + "w".repeat(40), Access.WRITE)
    private val reader = Token("lum_" + "r".repeat(40), Access.READ)
    private val handler = McpHandler({ listOf(writer, reader) }, data, "1.0.0")

    private fun call(name: String, args: JSONObject = JSONObject(), token: Token = writer): JSONObject = runBlocking {
        val body = JSONObject().put("jsonrpc", "2.0").put("id", 1).put("method", "tools/call").put("params", JSONObject().put("name", name).put("arguments", args))
        JSONObject(handler.handle("POST", "/mcp", mapOf("Authorization" to "Bearer ${token.secret}"), emptyMap(), body.toString()).body).getJSONObject("result")
    }
    private fun ok(name: String, args: JSONObject = JSONObject(), token: Token = writer) =
        call(name, args, token).also { assertFalse(it.toString(), it.optBoolean("isError")) }.getJSONObject("structuredContent")
    private fun code(name: String, args: JSONObject, token: Token = writer) = call(name, args, token).getJSONObject("structuredContent").getJSONObject("error").getString("code")
    private fun ids(vararg k: String) = JSONArray(k.toList())

    /** What the person would see of the last question. */
    private fun plan() = runBlocking { data.asked.last().let { Plan.of(it.tool, it.args, data) } }
    private fun moves() = plan().let { p -> val c = p.change as Change.Move; Triple(p.items.size, c.album, c.from) }

    @Test fun writesNeedAWriteTokenAndReadsDoNot() {
        listOf("gallery_copy", "gallery_move", "gallery_album_rename", "gallery_album_merge", "gallery_album_delete", "gallery_export_pdf",
            "gallery_memory_remove", "gallery_motion_off").forEach { assertEquals(it, "READ_ONLY", code(it, JSONObject(), reader)) }
        ok("gallery_qr_read", JSONObject().put("id", "i1"), reader)
        ok("gallery_crop_suggest", JSONObject().put("id", "i1"), reader)
    }

    @Test fun copySkipsWhatIsAlreadyThere() {
        val r = ok("gallery_copy", JSONObject().put("ids", ids("i1", "i2", "i3")).put("album", "Familia"))
        assertEquals(1, r.getInt("waiting_confirmation")); assertFalse(r.getBoolean("done")); assertEquals(2, r.getInt("already_there"))   // i3 is in Familia, i1 has a twin there
        assertEquals(listOf("i2") to Change.Copy("Familia"), plan().let { p -> p.items.map { it.key } to p.change })
        assertEquals("INVALID_ARGUMENT", code("gallery_copy", JSONObject().put("ids", ids("i1")).put("album", "a/b")))
        assertEquals("NOT_FOUND", code("gallery_copy", JSONObject().put("ids", ids("i99")).put("album", "X")))
    }

    @Test fun movingWaitsForThePhone() {
        val r = ok("gallery_move", JSONObject().put("ids", ids("i1", "i3")).put("album", "Familia"))
        assertEquals(1, r.getInt("waiting_confirmation")); assertTrue(r.getBoolean("confirm_on_phone")); assertEquals(1, r.getInt("already_there"))
        ok("gallery_album_rename", JSONObject().put("album", "Viajes").put("name", "Playas"))
        assertEquals(Triple(2, "Playas", "Viajes"), moves())
        assertEquals("INVALID_ARGUMENT", code("gallery_album_rename", JSONObject().put("album", "Viajes").put("name", "familia")))
        assertEquals("NOT_FOUND", code("gallery_album_rename", JSONObject().put("album", "Nada").put("name", "X")))
        ok("gallery_album_merge", JSONObject().put("album", "Viajes").put("into", "Familia"))
        assertEquals(Triple(2, "Familia", "Viajes"), moves())
        assertEquals("INVALID_ARGUMENT", code("gallery_album_merge", JSONObject().put("album", "Viajes").put("into", "Viajes")))
        val removed = ok("gallery_album_delete", JSONObject().put("album", "Familia"))
        assertTrue(removed.getBoolean("photos_kept"))
        assertEquals(Triple(2, null, "Familia"), moves())
    }

    @Test fun pdfMemoriesCropsQrMotionAndStats() {
        assertEquals(2, ok("gallery_export_pdf", JSONObject().put("ids", ids("i1", "i2"))).getInt("pages"))
        assertEquals(listOf("i1", "i2"), (data.made.last() as Making.Pdf).items.map { it.key })
        assertEquals("NOT_FOUND", code("gallery_export_pdf", JSONObject().put("ids", ids("v5"))))
        val memory = ok("gallery_memories").getJSONArray("memories").getJSONObject(0)
        val id = memory.getString("id")
        ok("gallery_memory_remove", JSONObject().put("memory", id).put("ids", ids("i6"))); assertTrue(data.prefs.memoryOut.isEmpty())
        data.prefs = (plan().change as Change.Albums).after
        assertTrue("$id/i6" in data.prefs.memoryOut)
        assertEquals(1, ok("gallery_memories").getJSONArray("memories").getJSONObject(0).getInt("count"))
        ok("gallery_memory_remove", JSONObject().put("memory", id).put("ids", ids("i6")).put("back", true)); data.prefs = (plan().change as Change.Albums).after
        assertTrue(data.prefs.memoryOut.isEmpty())
        val crop = ok("gallery_crop_suggest", JSONObject().put("id", "i1").put("ratio", "4:5")).getJSONArray("crops").getJSONObject(0)
        assertEquals(0.7, crop.getDouble("right"), 1e-6)
        assertEquals("INVALID_ARGUMENT", code("gallery_crop_suggest", JSONObject().put("id", "i1").put("ratio", "wide")))
        val qr = ok("gallery_qr_read", JSONObject().put("id", "i1"))
        assertEquals("link", qr.getString("kind")); assertEquals("https://example.org/menu", qr.getString("text"))
        assertEquals("NO_QR", code("gallery_qr_read", JSONObject().put("id", "i2")))
        assertEquals("NO_MOTION_VIDEO", code("gallery_motion_off", JSONObject().put("id", "i2")))
        val stats = ok("gallery_stats", reader = true)
        assertEquals(6, stats.getInt("photos")); assertEquals(1, stats.getInt("videos")); assertEquals(1, stats.getInt("favorites"))
    }

    @Test fun editOpsEraseUpscaleExpandAndSlideshowLook() {
        val ops = JSONArray().put(JSONObject().put("op", "erase_mask").put("boxes", JSONArray().put(JSONObject().put("left", 0.1).put("top", 0.1).put("right", 0.2).put("bottom", 0.2))))
            .put(JSONObject().put("op", "upscale")).put(JSONObject().put("op", "expand").put("ratio", "1:1"))
        ok("gallery_edit_apply", JSONObject().put("id", "i1").put("ops", ops))
        val made = data.made.last() as Making.Edit
        assertEquals(3, made.ops.size)
        val big = JSONArray().put(JSONObject().put("op", "erase_mask").put("boxes", JSONArray().put(JSONObject().put("left", 0).put("top", 0).put("right", 1).put("bottom", 1))))
        assertEquals("INVALID_ARGUMENT", code("gallery_edit_apply", JSONObject().put("id", "i1").put("ops", big)))
        val show = ok("gallery_slideshow", JSONObject().put("theme", "film").put("aspect", "tall"))
        assertEquals("film", show.getString("theme")); assertEquals("tall", show.getString("aspect"))
        assertEquals("INVALID_ARGUMENT", code("gallery_slideshow", JSONObject().put("aspect", "4:3")))
    }

    private fun ok(name: String, reader: Boolean) = ok(name, JSONObject(), if (reader) this.reader else writer)
}
