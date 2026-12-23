package app.luma.gallery

import android.net.Uri
import app.luma.gallery.data.Media
import app.luma.gallery.edit.EditOp
import app.luma.gallery.edit.Face
import app.luma.gallery.edit.Looks
import app.luma.gallery.edit.PhotoLook
import app.luma.gallery.mcp.Access
import app.luma.gallery.mcp.GalleryData
import app.luma.gallery.mcp.Making
import app.luma.gallery.mcp.McpHandler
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

/** The editor's MCP tools of Luma 1.1: listed, good calls, errors; restoring only asks, and only with a write token. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class McpEditToolsTest {
    private fun m(id: Long, name: String, video: Boolean = false) =
        Media(id, Uri.parse("content://media/$id"), name, "Camera", 1_700_000_000, video, takenAt = 1_700_000_000_000)
    private val photo = m(1, "a.jpg"); private val edited = m(2, "b.jpg"); private val clip = m(3, "c.mp4", video = true)
    private val data = object : GalleryData {
        val made = ArrayList<Making>(); val asked = ArrayList<app.luma.gallery.mcp.Confirm>()
        override suspend fun media() = listOf(photo, edited, clip)
        override fun favorites() = emptySet<String>()
        override suspend fun make(what: Making): String? { made += what; return "Camera" }
        override fun originals() = setOf(edited.key)
        override fun ask(confirm: app.luma.gallery.mcp.Confirm) = asked.add(confirm)
        override suspend fun analyze(item: Media): PhotoLook =
            Looks.analyze(IntArray(100) { (0xFF shl 24) or (20 shl 16) or (20 shl 8) or 70 }, 10, 10, listOf(Face(5f, 4f, 2f)))
    }
    private val writer = Token("lum_" + "w".repeat(40), Access.WRITE)
    private val reader = Token("lum_" + "r".repeat(40), Access.READ)
    private val handler = McpHandler({ listOf(writer, reader) }, data, "1.1.0")

    private fun call(name: String, args: JSONObject = JSONObject(), token: Token = writer): JSONObject = runBlocking {
        val body = JSONObject().put("jsonrpc", "2.0").put("id", 1).put("method", "tools/call").put("params", JSONObject().put("name", name).put("arguments", args))
        JSONObject(handler.handle("POST", "/mcp", mapOf("Authorization" to "Bearer ${token.secret}"), emptyMap(), body.toString()).body).getJSONObject("result")
    }
    private fun ok(name: String, args: JSONObject = JSONObject(), token: Token = writer) =
        call(name, args, token).also { assertFalse(it.toString(), it.optBoolean("isError")) }.getJSONObject("structuredContent")
    private fun code(name: String, args: JSONObject, token: Token = writer) = call(name, args, token).getJSONObject("structuredContent").getJSONObject("error").getString("code")

    @Test fun readToolsAreListedAndRestoreNeedsAWriteToken() {
        val listed = runBlocking { JSONObject(handler.handle("POST", "/mcp", mapOf("Authorization" to "Bearer ${reader.secret}"), emptyMap(),
            """{"jsonrpc":"2.0","id":1,"method":"tools/list"}""").body) }.getJSONObject("result").getJSONArray("tools").toString()
        listOf("gallery_edit_options", "gallery_edit_analyze", "gallery_edit_originals").forEach { assertTrue(it, listed.contains("\"$it\"")) }
        assertFalse(listed.contains("gallery_edit_restore"))
        assertEquals("READ_ONLY", code("gallery_edit_restore", JSONObject().put("id", "i2"), reader))
        assertTrue(data.asked.isEmpty())
    }

    @Test fun optionsAndAnalysis() {
        val o = ok("gallery_edit_options", token = reader)
        assertTrue(o.getJSONArray("ops").toString().contains("blur_background"))
        assertEquals(0.0, o.getJSONObject("adjust").getJSONArray("vignette").getDouble(0), 0.0)
        assertEquals(-1.0, o.getJSONObject("adjust").getJSONArray("exposure").getDouble(0), 0.0)
        assertTrue(o.getJSONArray("aspects").toString().contains("r3_2"))
        assertEquals(9, o.getJSONArray("f_numbers").length())
        val look = ok("gallery_edit_analyze", JSONObject().put("id", "i1"), reader)
        assertTrue(look.getJSONArray("hints").toString().contains("dark"))
        assertEquals(1, look.getJSONArray("faces").length())
        assertEquals(3, look.getJSONObject("auto_adjust").getJSONArray("gain").length())
        assertEquals("INVALID_ARGUMENT", code("gallery_edit_analyze", JSONObject().put("id", "v3"), reader))
        assertEquals("NOT_FOUND", code("gallery_edit_analyze", JSONObject().put("id", "i99"), reader))
    }

    @Test fun originalsAndRestoreOnlyAsk() {
        val kept = ok("gallery_edit_originals", token = reader)
        assertEquals(1, kept.getInt("total")); assertEquals("i2", kept.getJSONArray("results").getJSONObject(0).getString("id"))
        val asked = ok("gallery_edit_restore", JSONObject().put("id", "i2"))
        assertTrue(asked.getBoolean("needs_confirmation")); assertFalse(asked.getBoolean("done")); assertEquals("i2", data.asked.single().args.getString("id"))
        assertEquals("NO_ORIGINAL", code("gallery_edit_restore", JSONObject().put("id", "i1")))
    }

    @Test fun newEditsGoToACopy() {
        ok("gallery_edit_apply", JSONObject().put("id", "i1").put("ops", JSONArray()
            .put(JSONObject().put("op", "auto_adjust").put("strength", 0.5))
            .put(JSONObject().put("op", "blur_background").put("f_number", 2))
            .put(JSONObject().put("op", "straighten").put("degrees", 3))))
        val edit = data.made.last() as Making.Edit
        assertEquals(3, edit.ops.size); assertTrue(edit.ops[1] is EditOp.Blur)
        assertEquals("INVALID_ARGUMENT", code("gallery_edit_apply", JSONObject().put("id", "i1").put("ops", JSONArray().put(JSONObject().put("op", "straighten").put("degrees", 90)))))
    }
}
