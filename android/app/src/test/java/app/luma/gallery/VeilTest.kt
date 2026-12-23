package app.luma.gallery

import android.net.Uri
import app.luma.gallery.data.Media
import app.luma.gallery.data.Veil
import app.luma.gallery.mcp.Access
import app.luma.gallery.mcp.Confirm
import app.luma.gallery.mcp.GalleryData
import app.luma.gallery.mcp.GalleryTools
import app.luma.gallery.mcp.Making
import app.luma.gallery.mcp.ToolFailure
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Codes, passwords and keys in the names of photos and albums, or in a QR code, never reach Arka, nor can they be guessed. */
@RunWith(RobolectricTestRunner::class)
class VeilTest {
    private var n = 0L
    private fun m(name: String, folder: String) = Media(++n, Uri.parse("content://media/$n"), name, folder, 1_700_000_000 - n * 100, false)
    private val secrets = listOf(m("clave banco 4821.jpg", "Camera"), m("PIN 7731.png", "Viajes"), m("gatito88.jpg", "Contraseñas"), m("lorito.jpg", "Contraseñas"),
        m("829104.jpg", "Código de acceso"), m("playa.jpg", "Clave 5566"), m("tarjeta 4539 1488 0343 6467.jpg", "Descargas varias"))
    private val hidden = listOf("4821", "7731", "gatito", "lorito", "829104", "5566", "4539", "6467")
    private val data = object : GalleryData {
        var qr = ""
        val asked = ArrayList<Confirm>(); val made = ArrayList<Making>()
        override suspend fun media() = secrets
        override fun favorites() = setOf("i1", "i999")
        override suspend fun trash() = secrets
        override fun originals() = secrets.map { it.key }.toSet()
        override fun places() = secrets.associate { it.key to (1.0 to 2.0) } + ("i999" to (3.0 to 4.0))
        override suspend fun readQr(item: Media) = qr
        override suspend fun make(what: Making): String { made += what; return "Clave 5566" }
        override fun ask(confirm: Confirm) = asked.add(confirm)
    }
    private fun call(name: String, vararg args: Pair<String, Any>) = runBlocking { GalleryTools.call(name, JSONObject().apply { args.forEach { (k, v) -> put(k, v) } }, Access.WRITE, data) }
    private fun code(name: String, vararg args: Pair<String, Any>) = assertThrows(ToolFailure::class.java) { call(name, *args) }

    @Test fun codesNeverLeave() {
        val out = listOf(call("gallery_recent"), call("gallery_albums"), call("gallery_search", "query" to "fotos"), call("gallery_by_date", "from" to "2023-01-01", "to" to "2024-01-01"),
            call("gallery_trash"), call("gallery_edit_originals"), call("gallery_year_cover"), call("gallery_info", "id" to "i1"), call("gallery_info", "id" to "i5"),
            call("gallery_motion_off", "id" to "i6"), call("gallery_edit_apply", "id" to "i1", "ops" to JSONArray().put(JSONObject().put("op", "enhance"))))
        out.forEach { o -> hidden.forEach { s -> assertFalse("$s en $o", s in o.toString()) } }
        out.filter { it.toString().contains("results") }.forEach { assertTrue(it.toString(), it.getBoolean("hidden")) }
        assertEquals("clave banco 4821.jpg", (data.made.last() as Making.Edit).item.name)                        // on the phone nothing is covered
    }

    /** What is in the vault is no longer in the gallery: not even counted. */
    @Test fun whatIsInTheVaultIsNotCounted() {
        assertEquals(1, call("gallery_stats").getInt("favorites")); assertEquals(secrets.size, call("gallery_places").getInt("photos_read"))
    }

    @Test fun hiddenNamesCantBeGuessed() {
        (hidden + listOf("4", "48", "77", "55")).forEach { assertEquals(it, 0, call("gallery_search", "query" to it).getInt("total")) }
        assertEquals(1, call("gallery_search", "query" to "clave banco").getInt("total"))
        listOf("Clave 5566", "Clave 5567").forEach { album ->
            assertEquals(0, call("gallery_recent", "album" to album).getInt("total")); assertEquals(0, call("gallery_slideshow", "album" to album).getInt("photos"))
            listOf("gallery_album_delete", "gallery_album_cover").forEach { assertEquals("NOT_FOUND", code(it, "album" to album).code) }
            assertEquals("NOT_FOUND", code("gallery_album_set_visible", "album" to album, "visible" to false).code)
            assertEquals("NOT_FOUND", code("gallery_album_reorder", "sort" to "custom", "order" to JSONArray(listOf(album))).code)
            assertEquals("NOT_FOUND", code("gallery_album_merge", "album" to "Viajes", "into" to album).code)
            assertEquals("HIDDEN_TEXT", code("gallery_move", "ids" to JSONArray(listOf("i6")), "album" to album).code)
            assertEquals("HIDDEN_TEXT", code("gallery_copy", "ids" to JSONArray(listOf("i6")), "album" to album).code)
            assertEquals("HIDDEN_TEXT", code("gallery_album_rename", "album" to "Viajes", "name" to album).code)
        }
        assertEquals("HIDDEN_TEXT", code("gallery_album_rename", "album" to "Viajes", "name" to "Clave ••••").code)
        assertTrue(data.asked.isEmpty())
    }

    /** What cameras and phones write by themselves, and everyday names, stay as they are. */
    @Test fun everydayNamesStayWhole() {
        listOf("IMG_20240315_123456.jpg", "IMG_20240315_123456789.jpg", "20240315_123456.jpg", "PXL_20240315_123456789.MP.jpg", "VID_20240315_123456.mp4", "IMG-20240315-WA0012.jpg",
            "Screenshot_2024-03-15-12-34-56-123_com.whatsapp.jpg", "Screenshot_20240315-123456.png", "DSC01234.JPG", "IMG_1234.HEIC", "WhatsApp Image 2024-03-15 at 12.34.56.jpeg",
            "IMG_20240315_123456 editada.jpg", "IMG_20240315_123456 editada · Arka.jpg", "IMG_20240315_123456(1).jpg", "playa.jpg", "cumple de Ana.jpg")
            .forEach { assertEquals(it, Veil.of(m(it, "Camera")).name) }
        listOf("Viajes", "Familia", "WhatsApp Images", "Verano 2024", "Quito").forEach { assertEquals(it, Veil.folder(it)); assertFalse(Veil.hides(it)) }
        listOf("PIN 20240315.jpg", "clave_20240315_123456.jpg").forEach { assertTrue(it, '•' in Veil.of(m(it, "Camera")).name) }
        assertTrue('•' in Veil.of(m("IMG_4821.jpg", "PIN banco")).name)
    }

    @Test fun aQrCodeIsOftenAKey() {
        fun qr(text: String): JSONObject { data.qr = text; return call("gallery_qr_read", "id" to "i1") }
        listOf("WIFI:T:WPA;S:Casa;P:perrito;;" to "perrito", "otpauth://totp/Banco:ana?secret=JBSWY3DPEHPK3PXP" to "JBSW", "https://x.co/login?token=abcdef" to "abcdef",
            "https://x.co/r/a8Fk2Lm9" to "a8Fk2Lm9", "https://x.co/a#sesion" to "sesion", "https://ana:lorito@x.co/" to "lorito", "tg://login?token=AQIDBA" to "AQIDBA",
            "2@Abc123Def456Ghi789,xyz" to "Abc123", "JBSWY3DPEHPK3PXP" to "JBSW", "Tu código es 482913" to "482913", "mailto:a@b.co?body=lorito" to "lorito").forEach { (text, key) ->
            val r = qr(text); assertFalse("$key en $r", key in r.toString()); assertTrue(r.getBoolean("hidden"))
        }
        listOf("https://example.org/menu", "https://example.org", "Bienvenidos al hotel").forEach { t -> qr(t).let { assertEquals(t, it.getString("text")); assertFalse(it.has("hidden")) } }
        assertTrue("Casa" in qr("WIFI:T:WPA;S:Casa;P:perrito;;").getString("text"))
    }

    @Test fun whatShowsNothingIsShown() = assertEquals("a\uFFFDb\uFFFD", Veil.plain("a\u202Eb\u200B"))
}
