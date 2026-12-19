package app.luma.gallery

import android.net.Uri
import app.luma.gallery.data.AlbumPrefs
import app.luma.gallery.data.AlbumRules
import app.luma.gallery.data.Featured
import app.luma.gallery.data.Media
import app.luma.gallery.data.Memories
import app.luma.gallery.data.Memory
import app.luma.gallery.data.MotionPhoto
import app.luma.gallery.data.PdfPages
import app.luma.gallery.data.Qr
import app.luma.gallery.data.QrKind
import app.luma.gallery.data.SlideAspect
import app.luma.gallery.data.SlideTheme
import app.luma.gallery.data.Slideshow
import app.luma.gallery.data.WidgetContent
import app.luma.gallery.edit.Box
import app.luma.gallery.edit.Composition
import app.luma.gallery.edit.EditOps
import app.luma.gallery.edit.Expand
import app.luma.gallery.edit.Margins
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.math.abs

/** Pure rules added to 1.0 after the check against the spec: copies, albums, covers, memories, PDF, show, crops, QR… */
@RunWith(RobolectricTestRunner::class)   // Uri in Media
@Config(sdk = [34])
class RulesOneZeroTest {
    private val utc = ZoneOffset.UTC
    private fun m(id: Long, name: String, folder: String, taken: Long = 0, video: Boolean = false, size: Long = 10) =
        Media(id, Uri.parse("content://media/$id"), name, folder, taken / 1000, video, size = size, takenAt = taken)
    private fun at(y: Int, mo: Int, d: Int) = LocalDate.of(y, mo, d).atStartOfDay(utc).toInstant().toEpochMilli()

    @Test fun copyAndMoveSkipWhatIsAlreadyThere() {
        val a = m(1, "x.jpg", "Viajes"); val b = m(2, "y.jpg", "Camera"); val twin = m(3, "Y.JPG", "Viajes"); val c = m(4, "z.jpg", "Camera")
        val media = listOf(a, b, twin, c)
        assertEquals(listOf(c), AlbumRules.toCopy(listOf(a, b, c), "viajes", media))
        assertEquals(listOf(b, c), AlbumRules.toMove(listOf(a, b, c), "Viajes"))
    }

    @Test fun albumSettingsFollowARenameMergeOrRemove() {
        val p = AlbumPrefs(order = listOf("A", "B"), others = setOf("A"), covers = mapOf("A" to "i1", "B" to "i2"))
        val renamed = AlbumRules.renamed(p, "A", "C")
        assertEquals(listOf("C", "B"), renamed.order); assertEquals(setOf("C"), renamed.others); assertEquals("i1", renamed.covers["C"])
        val merged = AlbumRules.renamed(p, "A", "B")
        assertEquals(listOf("B"), merged.order); assertEquals("i2", merged.covers["B"])
        val gone = AlbumRules.renamed(p, "A", null)
        assertEquals(listOf("B"), gone.order); assertTrue(gone.others.isEmpty()); assertEquals(setOf("B"), gone.covers.keys)
    }

    @Test fun slidingAYearCoverGoesRound() {
        val y = (1L..3L).map { m(it, "$it.jpg", "Camera", at(2024, 1, it.toInt())) } + m(9, "v.mp4", "Camera", at(2024, 2, 1), video = true)
        assertEquals("i2", AlbumRules.nextCover(y, 2024, "i3", 1, utc))
        assertEquals("i3", AlbumRules.nextCover(y, 2024, "i1", 1, utc))       // newest first, then round
        assertEquals("i1", AlbumRules.nextCover(y, 2024, "i3", -1, utc))
        assertNull(AlbumRules.nextCover(y, 2023, null, 1, utc))
    }

    @Test fun memoriesLosePhotosTakenOut() {
        val mem = Memory("day-2024", Memory.Kind.ON_THIS_DAY, listOf(m(1, "a", "C"), m(2, "b", "C")), 2024)
        val out = Memories.remove(emptySet(), "day-2024", listOf("i1"))
        assertEquals(listOf("i2"), Memories.without(listOf(mem), out).single().items.map { it.key })
        assertTrue(Memories.without(listOf(mem), Memories.remove(out, "day-2024", listOf("i2"))).isEmpty())
    }

    @Test fun pdfPagesAreLimitedAndReordered() {
        val many = (1L..60L).map { m(it, "$it.jpg", "C") } + m(99, "v.mp4", "C", video = true)
        assertEquals(PdfPages.MAX, PdfPages.pick(many).size); assertEquals(10, PdfPages.leftOut(many))
        val three = many.take(3)
        assertEquals(listOf("i2", "i3", "i1"), PdfPages.move(three, 0, 2).map { it.key })
        assertEquals(three, PdfPages.move(three, 5, 0))
        assertEquals(2, PdfPages.dropAt(0, 130f, 64f, 3)); assertEquals(0, PdfPages.dropAt(1, -200f, 64f, 3))
    }

    @Test fun slideshowFrameAndTheme() {
        assertEquals(listOf(0f, 0f, 1080f, 1920f), Slideshow.frame(SlideAspect.FULL, 1080f, 1920f))
        val wide = Slideshow.frame(SlideAspect.WIDE, 1080f, 1920f)
        assertEquals(1080f, wide[2]); assertEquals(607.5f, wide[3]); assertEquals((1920f - 607.5f) / 2, wide[1])
        val square = Slideshow.frame(SlideAspect.SQUARE, 2000f, 1000f)
        assertEquals(listOf(500f, 0f, 1000f, 1000f), square)
        assertEquals(0f, Slideshow.margin(SlideTheme.CLASSIC)); assertTrue(Slideshow.margin(SlideTheme.FILM) > Slideshow.margin(SlideTheme.LIGHT))
    }

    @Test fun expandMirrorsTheBorders() {
        assertEquals(Margins(0, 1, 0, 1), Expand.margins(4, 2, 4f / 4f).let { Margins(it.left, it.top, it.right, it.bottom) })
        assertEquals(Margins(1, 0, 1, 0), Expand.margins(2, 4, 1f))
        assertEquals(Margins(10, 5, 10, 5), Expand.margins(100, 50, null))
        assertEquals(Margins(0, 0, 0, 0), Expand.margins(100, 100, 1f))
        // A 2×1 photo [a b] grown by one pixel on each side: b a | a b | b a, rows mirrored too.
        val out = Expand.mirror(intArrayOf(1, 2), 2, 1, Margins(1, 1, 1, 1))
        assertArrayEquals(intArrayOf(1, 1, 2, 2, 1, 1, 2, 2, 1, 1, 2, 2), out)
        assertEquals(0, Expand.reflect(-1, 5)); assertEquals(4, Expand.reflect(5, 5)); assertEquals(3, Expand.reflect(6, 5))
        assertEquals(16f / 9f, EditOps.ratio("16:9")); assertNull(EditOps.ratio("more"))
    }

    @Test fun suggestedCropPutsTheDetailOnAThirdsPoint() {
        val w = 48; val h = 48
        val lum = IntArray(w * h)
        for (y in 20..23) for (x in 20..23) lum[y * w + x] = 255            // one small bright square in the middle
        val best = Composition.suggest(Composition.energy(lum, w, h), w, h).first().box
        val cx = (22f / w - best.left) / best.width; val cy = (22f / h - best.top) / best.height
        assertTrue("x=$cx", abs(cx - 1f / 3) < 0.12f || abs(cx - 2f / 3) < 0.12f)
        assertTrue("y=$cy", abs(cy - 1f / 3) < 0.12f || abs(cy - 2f / 3) < 0.12f)
        val ideas = Composition.suggest(Composition.energy(lum, w, h), w, h, aspect = 1f)
        assertTrue(ideas.size in 2..3)
        assertTrue(ideas.zipWithNext().all { (a, b) -> a.score >= b.score })
        assertEquals(Box.FULL, Composition.suggest(FloatArray(w * h), w, h).single().box)   // a blank photo: nothing to suggest
    }

    @Test fun qrCodesAreReadOnThePhone() {
        val matrix = QRCodeWriter().encode("https://example.org/menu", BarcodeFormat.QR_CODE, 200, 200)
        val px = IntArray(200 * 200) { if (matrix[it % 200, it / 200]) 0xFF000000.toInt() else -1 }
        assertEquals("https://example.org/menu", Qr.read(px, 200, 200))
        assertNull(Qr.read(IntArray(200 * 200) { -1 }, 200, 200))
        assertEquals(QrKind.LINK, Qr.kind("https://a.b")); assertEquals(QrKind.PHONE, Qr.kind("tel:123"))
        assertEquals(QrKind.WIFI, Qr.kind("WIFI:S:Casa;T:WPA;P:x;;")); assertEquals("Casa", Qr.wifiName("WIFI:S:Casa;T:WPA;P:x;;"))
        assertEquals(QrKind.TEXT, Qr.kind("hola"))
    }

    @Test fun motionOffKeepsOnlyThePicture() {
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 1, 2, 3, 0xFF.toByte(), 0xD9.toByte())
        val mp4 = byteArrayOf(0, 0, 0, 16) + "ftypisom".toByteArray() + ByteArray(8)
        assertArrayEquals(jpeg, MotionPhoto.still(jpeg + mp4))
        assertNull(MotionPhoto.still(jpeg))
    }

    @Test fun widgetContentFollowsTheSwitch() {
        val photo = m(1, "a.jpg", "Camera", at(2020, 3, 4))
        assertEquals(WidgetContent.Off, Featured.content(false, true, { listOf(photo) }, emptySet()))
        assertEquals(WidgetContent.NoAccess, Featured.content(true, false, { listOf(photo) }, emptySet()))
        assertEquals(WidgetContent.Empty, Featured.content(true, true, { emptyList() }, emptySet()))
        assertEquals(WidgetContent.Photo(photo), Featured.content(true, true, { listOf(photo) }, emptySet(), LocalDate.of(2026, 3, 4), utc))
    }
}
