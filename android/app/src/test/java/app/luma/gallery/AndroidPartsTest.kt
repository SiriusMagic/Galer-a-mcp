package app.luma.gallery

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import app.luma.gallery.data.AlbumSettings
import app.luma.gallery.data.Media
import app.luma.gallery.data.MediaWriter
import app.luma.gallery.data.PdfPages
import app.luma.gallery.data.WidgetContent
import app.luma.gallery.edit.Render
import app.luma.gallery.widget.FeaturedWidget
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * The Android side of 1.0, with Robolectric: HD ×2, Ampliar and Encuadre on real bitmaps, the share intent, the widget's
 * views and switch, and MediaWriter copying, moving and making a PDF against a small fake MediaStore.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AndroidPartsTest {
    private val context get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private fun photo(w: Int, h: Int, color: Int = 0xFF336699.toInt()) = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }

    /** A tiny MediaStore: rows in memory, each file in a temp folder. */
    class FakeMedia : ContentProvider() {
        val rows = LinkedHashMap<Uri, ContentValues>()
        private val dir by lazy { File(System.getProperty("java.io.tmpdir"), "luma-fake-${System.nanoTime()}").apply { mkdirs() } }
        private var next = 100L
        override fun onCreate() = true
        override fun insert(uri: Uri, values: ContentValues?): Uri {
            val item = Uri.withAppendedPath(uri, (next++).toString())
            rows[item] = ContentValues(values); return item
        }
        override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?): Int {
            val row = rows[uri] ?: return 0
            row.putAll(values); return 1
        }
        override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = if (rows.remove(uri) != null) 1 else 0
        override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?): Cursor? {
            val row = rows[uri] ?: return null
            val cols = projection ?: arrayOf(MediaStore.MediaColumns.RELATIVE_PATH)
            return MatrixCursor(cols).apply { addRow(cols.map { row.get(it) }) }
        }
        override fun getType(uri: Uri) = rows[uri]?.getAsString(MediaStore.MediaColumns.MIME_TYPE)
        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
            val file = File(dir, uri.lastPathSegment!!)
            return ParcelFileDescriptor.open(file, ParcelFileDescriptor.parseMode(mode))
        }
        fun bytes(uri: Uri) = File(dir, uri.lastPathSegment!!).readBytes()
    }

    private lateinit var store: FakeMedia

    @Before fun fakeStore() { store = Robolectric.setupContentProvider(FakeMedia::class.java, MediaStore.AUTHORITY) }

    private fun existing(id: Long, name: String, folder: String, bytes: ByteArray): Media {
        val uri = store.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name); put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "Pictures/$folder/")
        })
        context.contentResolver.openOutputStream(uri)!!.use { it.write(bytes) }
        return Media(id, uri, name, folder, 0, false, size = bytes.size.toLong())
    }

    @Test fun upscaleDoublesAndExpandMirrors() {
        val up = Render.upscale(photo(300, 200))
        assertEquals(600, up.width); assertEquals(400, up.height)
        val capped = Render.upscale(photo(3000, 1000), maxSide = 4096)
        assertEquals(4096, capped.width)
        val src = photo(200, 100).apply { setPixel(0, 50, 0xFFFF0000.toInt()) }
        val square = Render.expand(src, 1f)
        assertEquals(200, square.width); assertEquals(200, square.height)
        val more = Render.expand(src, null)
        assertEquals(240, more.width); assertEquals(120, more.height)
        assertEquals(0xFFFF0000.toInt(), more.getPixel(19, 60))   // the red pixel's mirror image just outside the old edge
        assertTrue(Render.suggestCrops(photo(400, 300), 1f).isNotEmpty())
    }

    @Test fun shareIntentCarriesOnlyThePickedItems() {
        val a = Media(1, Uri.parse("content://media/1"), "a.jpg", "C", 0, false)
        val v = Media(2, Uri.parse("content://media/2"), "v.mp4", "C", 0, true)
        assertNull(Sharing.intent(emptyList()))
        val one = Sharing.intent(listOf(a))!!
        assertEquals(Intent.ACTION_SEND, one.action); assertEquals("image/*", one.type)
        assertEquals(a.uri, one.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java))
        assertTrue(one.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        val two = Sharing.intent(listOf(a, v))!!
        assertEquals(Intent.ACTION_SEND_MULTIPLE, two.action); assertEquals("*/*", two.type)
        assertEquals(listOf(a.uri, v.uri), two.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java))
        assertEquals("video/*", Sharing.intent(listOf(v))!!.type)
    }

    @Test fun widgetSaysWhyThereIsNoPhotoAndFollowsTheSwitch() {
        val root = FrameLayout(context)
        val off = FeaturedWidget.views(context, WidgetContent.Off, null).apply(context, root)
        val text = off.findViewById<TextView>(R.id.widget_empty)
        assertEquals(View.VISIBLE, text.visibility); assertEquals(context.getString(R.string.widget_off), text.text.toString())
        val shown = FeaturedWidget.views(context, WidgetContent.Photo(Media(1, Uri.parse("content://media/1"), "a.jpg", "C", 0, false)), photo(10, 10)).apply(context, root)
        assertEquals(View.GONE, shown.findViewById<TextView>(R.id.widget_empty).visibility)
        assertTrue(AlbumSettings(context).widget)
        FeaturedWidget.setOn(context, false)
        assertFalse(AlbumSettings(context).widget)
        FeaturedWidget.setOn(context, true)
        assertTrue(AlbumSettings(context).widget)
    }

    @Test fun copyMoveAndRemoveAlbumThroughMediaStore() = runBlocking {
        val writer = MediaWriter(context)
        val a = existing(1, "a.jpg", "Viajes", byteArrayOf(1, 2, 3))
        assertEquals(1, writer.copy(listOf(a), "Familia"))
        val copy = store.rows.entries.last()
        assertEquals("Pictures/Familia/", copy.value.getAsString(MediaStore.MediaColumns.RELATIVE_PATH))
        assertEquals(0, copy.value.getAsInteger(MediaStore.MediaColumns.IS_PENDING))
        assertTrue(store.bytes(copy.key).contentEquals(byteArrayOf(1, 2, 3)))
        assertEquals("Pictures/Viajes/", store.rows[a.uri]!!.getAsString(MediaStore.MediaColumns.RELATIVE_PATH))   // the original stays
        assertEquals(1, writer.move(listOf(a), "Playas"))
        assertEquals("Pictures/Playas/", store.rows[a.uri]!!.getAsString(MediaStore.MediaColumns.RELATIVE_PATH))
        assertEquals(1, writer.move(listOf(a), null))                     // «Quitar solo el álbum»
        assertEquals("Pictures/", store.rows[a.uri]!!.getAsString(MediaStore.MediaColumns.RELATIVE_PATH))
        val missing = Media(9, Uri.parse("content://media/external/images/media/9"), "x.jpg", "X", 0, false)
        assertEquals(0, writer.move(listOf(missing), "Playas"))
    }

    /** Robolectric has no PDF engine: the pages go to this fake, which writes what it was given. */
    class FakePdf : app.luma.gallery.data.PdfSink {
        val pages = ArrayList<Triple<Int, Int, android.graphics.Rect>>()
        var closed = false
        override fun page(number: Int, bitmap: Bitmap, box: android.graphics.Rect) { pages += Triple(number, bitmap.width, box) }
        override fun writeTo(out: java.io.OutputStream) = out.write("%PDF-fake ${pages.size}".toByteArray())
        override fun close() { closed = true }
    }

    @Test fun pdfHasOnePagePerPhotoInOrder() = runBlocking {
        val fake = FakePdf()
        val writer = MediaWriter(context) { fake }
        val uri = writer.pdf(3, "Prueba") { i -> photo(100 + i, 80) }
        assertNotNull(uri)
        assertEquals(listOf(1 to 100, 2 to 101, 3 to 102), fake.pages.map { it.first to it.second })
        assertTrue(fake.closed)
        val row = store.rows[uri]!!
        assertEquals("Prueba.pdf", row.getAsString(MediaStore.MediaColumns.DISPLAY_NAME))
        assertEquals("application/pdf", row.getAsString(MediaStore.MediaColumns.MIME_TYPE))
        assertEquals("Documents/Luma", row.getAsString(MediaStore.MediaColumns.RELATIVE_PATH))
        assertEquals("%PDF-fake 3", String(store.bytes(uri!!)))
        // A wide photo fills the width inside the margins and is centred up and down.
        val box = MediaWriter.fit(1000, 500)
        assertEquals(MediaWriter.MARGIN, box.left); assertEquals(MediaWriter.A4_W - MediaWriter.MARGIN, box.right)
        assertTrue(kotlin.math.abs(MediaWriter.A4_H / 2 - (box.top + box.bottom) / 2) <= 1)
        // exportPdf: videos skipped, at most PdfPages.MAX pages, in the order given.
        val shots = (1L..3L).map { existing(it, "$it.jpg", "C", byteArrayOf(it.toByte())) }
        val fake2 = FakePdf()
        val video = Media(50, Uri.parse("content://media/external/video/media/50"), "v.mp4", "C", 0, true)
        assertNull(MediaWriter(context) { fake2 }.exportPdf(listOf(video), "Nada"))
        assertTrue(PdfPages.pick(shots.reversed() + video).map { it.key } == listOf("i3", "i2", "i1"))
    }

    /** What an AI made says so in its name; what the person makes doesn't, and the original stays as it was. */
    @Test fun whatArkaMakesSaysSo() = runBlocking {
        val fake = FakePdf(); val a = existing(1, "playa.jpg", "Viajes", byteArrayOf(1, 2, 3))
        val arka = MediaWriter(context, mark = " · Arka") { fake }
        fun last() = store.rows.values.last().getAsString(MediaStore.MediaColumns.DISPLAY_NAME)
        arka.saveEdited(a, photo(10, 10)); assertEquals("playa editada · Arka.jpg", last())
        arka.saveJpeg(photo(10, 10), "Collage 2026", "Collages"); assertEquals("Collage 2026 · Arka.jpg", last())
        arka.pdf(1, "Luma") { photo(10, 10) }; assertEquals("Luma · Arka.pdf", last())
        MediaWriter(context).saveEdited(a, photo(10, 10)); assertEquals("playa editada.jpg", last())
        assertTrue(store.bytes(a.uri).contentEquals(byteArrayOf(1, 2, 3)))
    }
}
