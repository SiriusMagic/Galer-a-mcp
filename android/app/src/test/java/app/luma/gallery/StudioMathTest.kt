package app.luma.gallery

import app.luma.gallery.data.MotionPhoto
import app.luma.gallery.data.Slideshow
import app.luma.gallery.data.SlideshowPlan
import app.luma.gallery.data.TrimRules
import app.luma.gallery.data.ExifText
import app.luma.gallery.data.FlashState
import app.luma.gallery.edit.CollageLayout
import app.luma.gallery.edit.Collages
import app.luma.gallery.edit.ColorMath
import app.luma.gallery.edit.DocScan
import app.luma.gallery.edit.EditOp
import app.luma.gallery.edit.EditOps
import app.luma.gallery.edit.Inpaint
import app.luma.gallery.edit.Filter
import app.luma.gallery.edit.Gif
import app.luma.gallery.edit.Mark
import app.luma.gallery.edit.MarkContent
import app.luma.gallery.edit.MarkPlace
import app.luma.gallery.edit.Pt
import app.luma.gallery.edit.ScanMode
import app.luma.gallery.edit.Watermarks
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.time.ZoneOffset
import java.util.Locale
import kotlin.math.abs

/** Luma 1.0's own maths: filters, watermark, collage, scanner, fill, GIF, motion photos, trim, presentation, EXIF text. */
@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [34])
class StudioMathTest {
    @Test fun everyFilterIsItsOwnAndKeepsAlpha() {
        val grey = 0xFF808080.toInt()
        val outs = Filter.entries.map { ColorMath.apply(ColorMath.filter(it), grey) }
        assertTrue(outs.all { it ushr 24 == 0xFF })
        assertEquals(grey, outs[0])
        val colourful = 0xFF3C78B4.toInt()
        assertEquals(Filter.entries.size, Filter.entries.map { ColorMath.apply(ColorMath.filter(it), colourful) }.toSet().size)
        assertTrue(Filter.entries.size >= 20)
    }

    @Test fun watermarkWordsAndPlaces() {
        val at = java.time.LocalDateTime.of(2025, 6, 14, 18, 30).toInstant(ZoneOffset.UTC).toEpochMilli()
        assertTrue(Watermarks.words(Mark(MarkContent.STAMP), at, ZoneOffset.UTC, Locale.US)!!.contains("2025"))
        assertTrue(Watermarks.words(Mark(MarkContent.DATE), at, ZoneOffset.UTC, Locale.US)!!.contains("June"))
        assertNull(Watermarks.words(Mark(MarkContent.CUSTOM, text = "   "), at))
        assertEquals("Hola", Watermarks.words(Mark(MarkContent.CUSTOM, text = " Hola "), at))
        val (x, y) = Watermarks.anchor(MarkPlace.BOTTOM_RIGHT, 1000, 800, 200f, 30f, 8f)
        assertEquals(1000 - 28f - 200f, x, 0.01f); assertEquals(800 - 28f - 8f, y, 0.01f)
        val (cx, ty) = Watermarks.anchor(MarkPlace.TOP_LEFT, 1000, 800, 200f, 30f, 8f)
        assertEquals(28f, cx, 0.01f); assertEquals(58f, ty, 0.01f)
    }

    @Test fun collageCellsCoverTheCanvasWithGaps() {
        for (n in Collages.MIN..Collages.MAX) assertTrue("layout for $n", Collages.layoutsFor(n).all { it.count >= n } && Collages.layoutsFor(n).isNotEmpty())
        assertEquals(listOf(CollageLayout.GRID9), Collages.layoutsFor(7)); assertTrue(Collages.layoutsFor(1).isEmpty())
        CollageLayout.entries.forEach { layout ->
            val area = layout.cells.sumOf { (it.width * it.height).toDouble() }
            assertEquals(layout.name, 1.0, area, 0.001)
        }
        val cells = Collages.cells(CollageLayout.SIDE, 1000, 500, 10f)
        assertArrayEquals(floatArrayOf(10f, 10f, 495f, 490f), cells[0], 0.01f)
        assertArrayEquals(floatArrayOf(505f, 10f, 990f, 490f), cells[1], 0.01f)
        assertArrayEquals(intArrayOf(250, 0, 750, 1000), Collages.centerCrop(1000, 1000, 50f, 100f))
        assertArrayEquals(intArrayOf(0, 250, 1000, 750), Collages.centerCrop(1000, 1000, 100f, 50f))
    }

    /** A white sheet, tilted, on a dark table: the corners are found and straightened. */
    @Test fun scannerFindsAndStraightensThePage() {
        val w = 100; val h = 80
        val quad = listOf(Pt(20f, 10f), Pt(85f, 15f), Pt(80f, 70f), Pt(15f, 65f))
        val px = IntArray(w * h) { i -> if (inside(quad, i % w + .5f, i / w + .5f)) -1 else 0xFF202020.toInt() }
        val found = DocScan.corners(px, w, h)!!
        found.zip(quad).forEach { (f, q) -> assertTrue("$f vs $q", abs(f.x * w - q.x) < 3 && abs(f.y * h - q.y) < 3) }
        val m = DocScan.homography(quad, listOf(Pt(0f, 0f), Pt(1f, 0f), Pt(1f, 1f), Pt(0f, 1f)))!!
        val (u, v) = DocScan.map(m, 80.0, 70.0); assertEquals(1.0, u, 1e-6); assertEquals(1.0, v, 1e-6)
        val page = DocScan.warp(px, w, h, quad, 40, 30)!!
        assertTrue(page.count { it == -1 } > page.size * 0.9)
        assertNull(DocScan.corners(IntArray(w * h) { 0xFF202020.toInt() }, w, h))
        assertEquals(65 to 55, DocScan.pageSize(quad))
    }

    @Test fun scannerCleansShadowsAndMakesInkBlack() {
        val w = 60; val h = 40
        // Paper going from light to dark (a shadow), with a black line of ink.
        val px = IntArray(w * h) { i -> val x = i % w; val y = i / w; if (y == 20) 0xFF101010.toInt() else grey(230 - x * 2) }
        val doc = DocScan.clean(px, w, h, ScanMode.DOCUMENT)
        val left = doc[5 * w + 2] and 255; val right = doc[5 * w + 57] and 255
        assertTrue("paper is white on both sides: $left $right", left > 235 && right > 235)
        assertTrue((doc[20 * w + 30] and 255) < 80)
        val bw = DocScan.clean(px, w, h, ScanMode.BLACK_WHITE)
        assertEquals(0xFF000000.toInt(), bw[20 * w + 30]); assertEquals(-1, bw[5 * w + 30])
        assertArrayEquals(px, DocScan.clean(px, w, h, ScanMode.COLOR))
        assertTrue(DocScan.otsu(IntArray(256).also { it[40] = 50; it[240] = 50 }) in 40..239)
    }

    @Test fun fillRebuildsThePaintedSpot() {  // 1.1: «Quitar objetos» moved from diffusion to Telea's fast marching
        val w = 20; val h = 20
        val px = IntArray(w * h) { grey(200) }
        val mask = BooleanArray(w * h) { i -> i % w in 8..11 && i / w in 8..11 }
        mask.indices.filter { mask[it] }.forEach { px[it] = 0xFFFF0000.toInt() }
        val out = Inpaint.fill(px, w, h, mask)
        assertTrue(mask.indices.filter { mask[it] }.all { out[it] == grey(200) })
        assertArrayEquals(px, Inpaint.fill(px, w, h, BooleanArray(w * h)))
    }

    @Test fun gifIsValidAndItsPixelsComeBack() {
        val w = 16; val h = 8
        val frames = listOf(IntArray(w * h) { if (it % w < 8) 0xFFFF0000.toInt() else 0xFF0000FF.toInt() }, IntArray(w * h) { 0xFF00FF00.toInt() })
        val gif = Gif.encode(frames, w, h)
        assertEquals("GIF89a", String(gif, 0, 6)); assertEquals(0x3B, gif.last().toInt())
        val palette = Gif.palette(frames)
        val indices = ByteArray(w * h) { Gif.nearest(palette, frames[0][it] and 0xFFFFFF).toByte() }
        assertArrayEquals(indices, lzwDecode(Gif.lzw(indices, 8), 8, indices.size))
        val noisy = ByteArray(20_000) { ((it * 7919) % 251).toByte() }
        assertArrayEquals(noisy, lzwDecode(Gif.lzw(noisy, 8), 8, noisy.size))
        assertEquals(50, Gif.frameTimes(0, 9_000).size); assertEquals(listOf(1000L, 1100L), Gif.frameTimes(1000, 1200))
    }

    @Test fun motionPhotoVideoIsFound() {
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 1, 2, 3, 0xFF.toByte(), 0xD9.toByte())
        val mp4 = byteArrayOf(0, 0, 0, 24) + "ftypmp42".toByteArray() + ByteArray(16)
        assertEquals(jpeg.size, MotionPhoto.videoStart(jpeg + mp4))
        val xmp = "<x GCamera:MicroVideoOffset=\"${mp4.size}\"/>".toByteArray()
        val withXmp = jpeg.copyOfRange(0, 2) + xmp + jpeg.copyOfRange(2, jpeg.size) + mp4
        assertEquals(withXmp.size - mp4.size, MotionPhoto.videoStart(withXmp))
        assertNull(MotionPhoto.videoStart(jpeg))
    }

    @Test fun trimAndSlideshowRules() {
        assertEquals(0L to 1000L, TrimRules.clamp(-5, 200, 10_000))
        assertEquals(9000L to 10_000L, TrimRules.clamp(9800, 20_000, 10_000))
        assertEquals(0L to 800L, TrimRules.clamp(100, 500, 800))
        assertNull(Slideshow.at(SlideshowPlan(emptyList()), 0))
    }

    @Test fun exifNumbersReadLikeACamera() {
        assertEquals("f/1.8", ExifText.aperture(1.8)); assertEquals("f/2", ExifText.aperture(2.0))
        assertEquals("1/125 s", ExifText.exposure(0.008)); assertEquals("2 s", ExifText.exposure(2.0))
        assertEquals("4.7 mm · 26 mm (35 mm)", ExifText.focal(4.7, 26))
        assertEquals(FlashState.FIRED_AUTO, ExifText.flash(0x19)); assertEquals(FlashState.OFF, ExifText.flash(0x10))
        assertEquals(FlashState.AUTO_NOT_FIRED, ExifText.flash(0x18)); assertEquals(FlashState.FIRED, ExifText.flash(1))
    }

    @Test fun editOpsAreCheckedBeforeAnythingIsDone() {
        val ops = EditOps.parse(JSONArray().put(JSONObject().put("op", "filter").put("name", "amber"))
            .put(JSONObject().put("op", "watermark").put("content", "custom").put("text", "Luma").put("place", "top_left"))
            .put(JSONObject().put("op", "rotate").put("turns", 1)).put(JSONObject().put("op", "enhance")))
        assertEquals(EditOp.Colors(Filter.AMBER), ops[0]); assertEquals(MarkPlace.TOP_LEFT, (ops[1] as EditOp.Watermark).mark.place)
        fun bad(o: JSONObject) = runCatching { EditOps.parse(JSONArray().put(o)) }.exceptionOrNull()?.message
        assertTrue(bad(JSONObject().put("op", "filter").put("name", "nope"))!!.contains("gallery_filters"))
        assertTrue(bad(JSONObject().put("op", "adjust").put("contrast", 3))!!.contains("-1..1"))
        assertTrue(bad(JSONObject().put("op", "crop").put("left", .5).put("right", .52))!!.contains("5 %"))
        assertTrue(bad(JSONObject().put("op", "watermark").put("content", "custom"))!!.contains("text"))
        assertTrue(bad(JSONObject().put("op", "explode"))!!.contains("Unknown op"))
        assertNotEquals(null, runCatching { EditOps.parse(JSONArray()) }.exceptionOrNull())
    }

    private fun grey(v: Int) = (0xFF shl 24) or (v shl 16) or (v shl 8) or v

    private fun inside(q: List<Pt>, x: Float, y: Float): Boolean {
        var inside = false
        var j = q.size - 1
        for (i in q.indices) {
            if ((q[i].y > y) != (q[j].y > y) && x < (q[j].x - q[i].x) * (y - q[i].y) / (q[j].y - q[i].y) + q[i].x) inside = !inside
            j = i
        }
        return inside
    }

    /** A plain GIF LZW decoder, to check the encoder. */
    private fun lzwDecode(data: ByteArray, minSize: Int, count: Int): ByteArray {
        val clear = 1 shl minSize; val end = clear + 1
        val out = ByteArrayOutputStream()
        var table = ArrayList<ByteArray>()
        fun reset() { table = ArrayList((0 until clear).map { byteArrayOf(it.toByte()) }); table += ByteArray(0); table += ByteArray(0) }
        reset()
        var size = minSize + 1; var bits = 0L; var n = 0; var pos = 0
        var prev: ByteArray? = null
        while (true) {
            while (n < size && pos < data.size) { bits = bits or ((data[pos++].toLong() and 0xFF) shl n); n += 8 }
            if (n < size) break
            val code = (bits and ((1L shl size) - 1)).toInt(); bits = bits ushr size; n -= size
            if (code == clear) { reset(); size = minSize + 1; prev = null; continue }
            if (code == end) break
            val entry = if (code < table.size) table[code] else prev!! + prev[0]
            out.write(entry)
            if (prev != null) { table += prev + entry[0]; if (table.size == (1 shl size) && size < 12) size++ }
            prev = entry
        }
        return out.toByteArray().copyOf(count)
    }
}
