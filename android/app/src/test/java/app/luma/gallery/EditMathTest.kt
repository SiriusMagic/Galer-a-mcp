package app.luma.gallery

import app.luma.gallery.data.OriginalRules
import app.luma.gallery.data.SaveMode
import app.luma.gallery.edit.Adjust
import app.luma.gallery.edit.AdjustKind
import app.luma.gallery.edit.Aspect
import app.luma.gallery.edit.Blur
import app.luma.gallery.edit.Bokeh
import app.luma.gallery.edit.Box
import app.luma.gallery.edit.ColorMath
import app.luma.gallery.edit.EditRules
import app.luma.gallery.edit.Face
import app.luma.gallery.edit.Filter
import app.luma.gallery.edit.Inpaint
import app.luma.gallery.edit.Looks
import app.luma.gallery.edit.Mark
import app.luma.gallery.edit.MarkContent
import app.luma.gallery.edit.Masks
import app.luma.gallery.edit.MosaicStyle
import app.luma.gallery.edit.Patterns
import app.luma.gallery.edit.Pixels
import app.luma.gallery.edit.Pt
import app.luma.gallery.edit.Tone
import app.luma.gallery.edit.Watermarks
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset
import java.util.Locale
import kotlin.math.abs
import kotlin.math.sqrt

/** Luma 1.1's image math on plain buffers: adjustments, filter strength, auto, straighten, inpainting, blur, masks. */
class EditMathTest {
    private fun rgb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    private fun grey(v: Int) = rgb(v, v, v)
    private fun r(c: Int) = (c shr 16) and 255
    private fun g(c: Int) = (c shr 8) and 255
    private fun b(c: Int) = c and 255
    private fun variance(px: IntArray, idx: List<Int>): Double { val m = idx.map { r(px[it]) }.average(); return idx.map { (r(px[it]) - m) * (r(px[it]) - m) }.average() }

    @Test fun blurKeepsFlatAndSpreadsAPoint() {
        val w = 30; val h = 20
        val flat = IntArray(w * h) { grey(120) }
        assertArrayEquals(flat, Blur.argb(flat, w, h, 3))
        val dot = FloatArray(w * h).also { it[10 * w + 15] = 100f }
        val soft = Blur.plane(dot, w, h, 2)
        assertEquals(100f, soft.sum(), 0.5f)                                   // nothing lost
        assertTrue(soft[10 * w + 15] < 100f && soft[10 * w + 16] > 0f)           // spread out
        assertArrayEquals(dot, Blur.plane(dot, w, h, 0), 0f)
    }

    @Test fun untouchedAdjustChangesNothing() {
        val px = IntArray(64) { rgb(it * 3, 255 - it * 2, it) }
        assertArrayEquals(px, Tone.all(px, 8, 8, Adjust()))
        assertFalse(Adjust(brightness = .3f, tint = .2f).needsPixels)
        assertTrue(Adjust(exposure = .1f).needsPixels)
    }

    @Test fun exposureAndBlackPoint() {
        val up = Tone.levels(0.5f, 0f); val down = Tone.levels(-0.5f, 0f)
        assertTrue(up[128] > 160 && down[128] < 100)
        assertTrue((1..255).all { up[it] >= up[it - 1] })                       // never reverses
        assertEquals(0, up[0]); assertEquals(255, up[255])
        val black = Tone.levels(0f, 0.5f)
        assertEquals(0, black[30]); assertEquals(255, black[255])
        assertTrue(Tone.levels(0f, -0.5f)[0] >= 30)                               // faded blacks
        assertEquals(128, Tone.toSrgb(Tone.toLinear(128)))
    }

    @Test fun highlightsAndShadowsTouchTheirEnd() {
        val px = intArrayOf(grey(30), grey(220))
        val lifted = Tone.lightAndShade(px, 0f, 1f)
        assertTrue(r(lifted[0]) - 30 > r(lifted[1]) - 220 && r(lifted[0]) > 40)
        val tamed = Tone.lightAndShade(px, -1f, 0f)
        assertTrue(r(tamed[1]) < 210 && abs(r(tamed[0]) - 30) <= 5)
        val colour = Tone.lightAndShade(intArrayOf(rgb(40, 20, 10)), 0f, 1f)[0]
        assertTrue(r(colour) > g(colour) && g(colour) > b(colour))                // keeps its hue
    }

    @Test fun vibranceFavoursSoftColours() {
        val soft = rgb(140, 120, 110); val strong = rgb(250, 10, 10)
        val out = Tone.vibrance(intArrayOf(soft, strong), 1f)
        assertTrue(r(out[0]) - b(out[0]) > r(soft) - b(soft))
        assertTrue(abs(r(out[1]) - 250) <= 6)
    }

    @Test fun denoiseCalmsGrainButKeepsEdges() {
        val w = 40; val h = 40; val rnd = java.util.Random(4)
        val px = IntArray(w * h) { i -> val base = if (i % w < 20) 60 else 200; grey((base + rnd.nextInt(17) - 8).coerceIn(0, 255)) }
        val out = Tone.denoise(px, w, h, 1f)
        val flat = (0 until w * h).filter { it % w in 3..15 && it / w in 3..36 }
        assertTrue(variance(out, flat) < variance(px, flat) * 0.6)
        assertTrue(r(out[20 * w + 18]) < 90 && r(out[20 * w + 21]) > 170)         // the edge stays
    }

    @Test fun sharpnessClarityAndVignette() {
        val w = 40; val h = 20
        val px = IntArray(w * h) { if (it % w < 20) grey(100) else grey(150) }
        val sharp = Tone.unsharp(px, w, h, 1, 1.5f)
        assertTrue(r(sharp[10 * w + 19]) < 100 && r(sharp[10 * w + 20]) > 150)
        val vig = Tone.vignette(IntArray(w * h) { grey(200) }, w, h, 1f)
        assertTrue(r(vig[0]) < 120); assertEquals(200f, r(vig[10 * w + 20]).toFloat(), 2f)
        val clear = Tone.pixels(px, w, h, Adjust(clarity = 1f))
        assertTrue(r(clear[10 * w + 18]) <= 100 && r(clear[10 * w + 21]) >= 150)
    }

    @Test fun settersKeepEachSliderInRange() {
        val a = ColorMath.set(Adjust(), AdjustKind.VIGNETTE, -0.7f)
        assertEquals(0f, a.vignette)
        AdjustKind.entries.forEach { k -> assertEquals(0.4f, ColorMath.get(ColorMath.set(Adjust(), k, 0.4f), k)) }
        assertEquals(15, AdjustKind.entries.size)
    }

    @Test fun filterStrengthMovesFromNothingToAll() {
        assertArrayEquals(ColorMath.IDENTITY, ColorMath.filter(Filter.NOIR, 0f), 0f)
        assertArrayEquals(ColorMath.filter(Filter.NOIR), ColorMath.filter(Filter.NOIR, 1f), 1e-5f)
        val half = ColorMath.filter(Filter.MONO, 0.5f)
        val c = ColorMath.apply(half, rgb(200, 0, 0))
        assertTrue(r(c) in 101..199 && g(c) in 1..99)
    }

    @Test fun autoStretchesAndBalances() {
        // A dim photo with a blue cast.
        val px = IntArray(400) { i -> rgb(40 + i % 120, 45 + i % 120, 90 + i % 120) }
        val (hr, hg, hb) = Pixels.channelHistograms(px)
        val m = ColorMath.autoLevels(hr, hg, hb)
        val out = Tone.matrix(px, m)
        assertTrue(out.maxOf { r(it) } > 230 && out.minOf { r(it) } < 20)          // full range
        val means = listOf(out.map { r(it) }.average(), out.map { g(it) }.average(), out.map { b(it) }.average())
        assertTrue(means.max() - means.min() < 25)                                  // cast gone
        assertArrayEquals(ColorMath.IDENTITY, ColorMath.autoLevels(hr, hg, hb, 0f), 1e-6f)
        val looked = Looks.analyze(IntArray(400) { rgb(20, 20, 60) }, 20, 20, listOf(Face(5f, 5f, 3f)))
        assertTrue(looked.hints.containsAll(listOf("dark", "color_cast", "portrait")))
    }

    @Test fun straightenAndShapes() {
        assertEquals(1f, EditRules.straightenScale(400, 300, 0f), 1e-6f)
        assertEquals(sqrt(2f), EditRules.straightenScale(100, 100, 45f), 1e-4f)
        assertEquals(EditRules.straightenScale(400, 300, 10f), EditRules.straightenScale(400, 300, -10f))
        assertTrue(EditRules.straightenScale(400, 300, 20f) > EditRules.straightenScale(400, 300, 10f))
        assertEquals(Box.FULL, EditRules.frame(Aspect.ORIGINAL, 400, 300))
        val f = EditRules.frame(Aspect.R2_3, 400, 300)
        assertEquals(2f / 3f, f.width * 400 / (f.height * 300), 1e-3f)
        val moved = EditRules.dragCornerLocked(Box.FULL, 2, Pt(0.5f, 0.9f), 4f / 3f, 400, 300)
        assertEquals(0f, moved.left); assertEquals(0f, moved.top)
        assertEquals(4f / 3f, moved.width * 400 / (moved.height * 300), 1e-3f)
        assertTrue(moved.right <= 1f && moved.bottom <= 1f)
    }

    @Test fun teleaFollowsTheSurroundings() {
        // A left-to-right ramp with a hole: the hole is rebuilt close to the ramp.
        val w = 60; val h = 40
        val ramp = IntArray(w * h) { grey((it % w) * 4) }
        val mask = BooleanArray(w * h) { i -> i % w in 25..34 && i / w in 15..24 }
        val holed = ramp.copyOf().also { p -> mask.indices.filter { mask[it] }.forEach { p[it] = rgb(255, 0, 0) } }
        val out = Inpaint.fill(holed, w, h, mask)
        assertTrue(mask.indices.filter { mask[it] }.all { abs(r(out[it]) - r(ramp[it])) <= 16 && abs(g(out[it]) - r(ramp[it])) <= 16 })
        assertTrue(mask.indices.filter { !mask[it] }.all { out[it] == holed[it] })     // the rest is untouched
        // A big picture is worked on a smaller copy: still filled from around.
        val bw = 900; val bh = 300
        val big = IntArray(bw * bh) { grey(90) }
        val bigMask = Masks.boxes(listOf(Box(0.2f, 0.2f, 0.8f, 0.8f)), bw, bh)
        val filled = Inpaint.fill(big.copyOf().also { p -> bigMask.indices.filter { bigMask[it] }.forEach { p[it] = 0 } }, bw, bh, bigMask, maxSide = 200)
        assertTrue(bigMask.indices.filter { bigMask[it] }.all { abs(r(filled[it]) - 90) <= 2 })
    }

    @Test fun masksFromOutlinesAndBoxes() {
        val square = Masks.polygon(listOf(Pt(0.25f, 0.25f), Pt(0.75f, 0.25f), Pt(0.75f, 0.75f), Pt(0.25f, 0.75f)), 100, 100)
        assertEquals(0.25f, Masks.coverage(square), 0.02f)
        assertTrue(square[50 * 100 + 50]); assertFalse(square[10 * 100 + 10])
        val triangle = Masks.polygon(listOf(Pt(0f, 0f), Pt(1f, 0f), Pt(0f, 1f)), 100, 100)
        assertEquals(0.5f, Masks.coverage(triangle), 0.03f)
        val dot = BooleanArray(25).also { it[12] = true }
        assertEquals(9, Masks.grow(dot, 5, 5, 1).count { it })
        assertEquals(0f, Masks.coverage(Masks.polygon(listOf(Pt(0f, 0f), Pt(1f, 1f)), 10, 10)))
    }

    @Test fun bokehKeepsTheSubjectAndSoftensTheRest() {
        assertTrue(Bokeh.radius(1f, 1000) > Bokeh.radius(2.8f, 1000) && Bokeh.radius(2.8f, 1000) > Bokeh.radius(16f, 1000))
        val w = 120; val h = 90
        val checker = IntArray(w * h) { i -> if ((i % w / 4 + i / w / 4) % 2 == 0) grey(30) else grey(220) }
        val face = Bokeh.subjectFromFaces(listOf(Face(60f, 30f, 12f)), w, h)
        assertEquals(1f, face[30 * w + 60]); assertEquals(0f, face[2 * w + 2])
        val subject = Bokeh.feather(Bokeh.subjectAt(0.5f, 0.5f, w, h), w, h, 4)
        val wide = Bokeh.render(checker, w, h, subject, 1f)
        val narrow = Bokeh.render(checker, w, h, subject, 8f)
        val bg = (0 until w * h).filter { subject[it] == 0f && it % w < 25 }
        assertTrue(variance(wide, bg) < variance(narrow, bg))
        assertTrue(variance(wide, bg) < variance(checker, bg) * 0.3)
        assertEquals(checker[45 * w + 60], wide[45 * w + 60])                          // the subject stays sharp
        // No halo: a bright subject does not leak into the dark background around it.
        val spot = IntArray(w * h) { grey(10) }.also { p -> for (y in 35..55) for (x in 50..70) p[y * w + x] = grey(250) }
        val m = FloatArray(w * h).also { p -> for (y in 35..55) for (x in 50..70) p[y * w + x] = 1f }
        val out = Bokeh.render(spot, w, h, m, 1f)
        assertTrue(r(out[45 * w + 40]) < 30)
        val d = Bokeh.distance(m, w, h)
        assertTrue(d[45 * w + 60] == 0f && d[45 * w + 30] > d[45 * w + 45])
    }

    @Test fun patternsAndTextColour() {
        assertNull(Patterns.tile(MosaicStyle.PIXEL, 12, 0xFFFF0000))
        val stripes = Patterns.tile(MosaicStyle.STRIPES, 12, 0xFFFF0000)!!
        assertEquals(2, stripes.toSet().size)
        val dots = Patterns.tile(MosaicStyle.DOTS, 12, 0xFF00FF00)!!
        assertEquals(0xFF00FF00.toInt(), dots[6 * 12 + 6]); assertTrue(dots[0] != dots[6 * 12 + 6])
        assertEquals(0xFF111111, EditRules.onColor(0xFFFFFFFF)); assertEquals(0xFFFFFFFF, EditRules.onColor(0xFF000000))
        assertTrue(EditRules.mosaicCell(1000, 0.014f, MosaicStyle.COARSE) > EditRules.mosaicCell(1000, 0.014f, MosaicStyle.PIXEL))
    }

    @Test fun watermarkCanSayWhere() {
        val at = 1_750_000_000_000
        val words = Watermarks.words(Mark(MarkContent.DATE, withPlace = true), at, ZoneOffset.UTC, Locale.US, place = "0.180° S, 78.470° W")!!
        assertTrue(words.contains("2025") && words.endsWith("78.470° W"))
        assertEquals(Watermarks.words(Mark(MarkContent.DATE), at, ZoneOffset.UTC, Locale.US), Watermarks.words(Mark(MarkContent.DATE), at, ZoneOffset.UTC, Locale.US, place = "x"))
    }

    @Test fun keptOriginalsHaveLimitsAndSafeNames() {
        assertEquals("i12.orig", OriginalRules.fileName("i12"))
        assertEquals("etcpasswd.orig", OriginalRules.fileName("../etc/passwd"))
        val kept = (1..5).map { OriginalRules.Kept("i$it", 100, it.toLong()) }
        assertEquals(listOf("i2", "i1"), OriginalRules.toDrop(kept, maxCount = 3, maxBytes = 10_000))
        assertEquals(listOf("i4", "i3", "i2"), OriginalRules.toDrop(kept, maxCount = 10, maxBytes = 250, keep = "i1"))
        assertTrue(OriginalRules.toDrop(kept, maxCount = 1, maxBytes = 10_000, keep = "i1").none { it == "i1" })
    }

    @Test fun upscaleIsBicubicAndSharp() {
        assertEquals(1f, OldResample.kernel(0f), 1e-6f); assertEquals(0f, OldResample.kernel(1f), 1e-6f)
        assertEquals(0f, OldResample.kernel(2.5f), 0f)
        val flat = IntArray(16) { grey(77) }
        assertTrue(app.luma.gallery.edit.Resample.upscale(flat, 4, 4, 8, 8).all { it == grey(77) })
        val w = 20; val ramp = IntArray(w * 4) { grey(it % w * 12) }
        val big = app.luma.gallery.edit.Resample.upscale(ramp, w, 4, 40, 8, amount = 0f)
        assertTrue((1 until 38).all { r(big[it]) <= r(big[it + 1]) + 1 })            // the ramp stays a ramp
        val edge = IntArray(w * 4) { if (it % w < 10) grey(60) else grey(180) }
        val sharp = app.luma.gallery.edit.Resample.upscale(edge, w, 4, 40, 8)
        assertTrue(sharp.slice(0 until 40).minOf { r(it) } < 60 && sharp.slice(0 until 40).maxOf { r(it) } > 180)   // edge contrast up
    }

    /** The Rust engine gives, pixel by pixel, what Kotlin gave: noise, edges and transparency, any size and radius. */
    @Test fun enlargingAndBlurringAreAsBefore() {
        val rnd = java.util.Random(5)
        for ((w, h) in listOf(1 to 1, 2 to 2, 3 to 50, 61 to 47, 300 to 200)) {
            val px = IntArray(w * h) { if (rnd.nextInt(5) == 0) (if (rnd.nextBoolean()) -1 else -0x1000000) else rnd.nextInt() }
            for ((nw, nh) in listOf(2 * w to 2 * h, w + 1 to h + 7, maxOf(1, w / 2) to 3 * h)) for (amount in listOf(0f, 0.6f, 1.7f))
                assertArrayEquals("$w×$h $nw×$nh $amount", OldResample.upscale(px, w, h, nw, nh, amount), app.luma.gallery.edit.Resample.upscale(px, w, h, nw, nh, amount))
            for (r in listOf(0, 1, 2, 9, 70, 2500)) assertArrayEquals("$w×$h r$r", OldBlur.argb(px, w, h, r), app.luma.gallery.edit.Blur.argb(px, w, h, r))
        }
        assertNull(app.luma.gallery.data.Motor.enlarge(IntArray(4), 3, 3, 6, 6, 0f)); assertNull(app.luma.gallery.data.Motor.blur(IntArray(4), -1, -4, 1))
        assertNull(app.luma.gallery.data.Motor.enlarge(IntArray(4), 2, 2, 0, 99_999, 0f))
    }

    @Test fun cropsCanBeCentredOrDiagonalToo() {
        val w = 48; val h = 48
        val lum = IntArray(w * h)
        for (y in 22..25) for (x in 22..25) lum[y * w + x] = 255
        val e = app.luma.gallery.edit.Composition.energy(lum, w, h)
        val centred = app.luma.gallery.edit.Composition.suggest(e, w, h, rules = listOf(app.luma.gallery.edit.CropRule.CENTER)).first().box
        val cx = (24f / w - centred.left) / centred.width
        assertEquals(0.5f, cx, 0.1f)
        val many = app.luma.gallery.edit.Composition.suggestMany(e, w, h, listOf(null, 1f, 16f / 9f), perRule = 2)
        assertEquals(3, many.size)
        many.values.forEach { ideas -> assertEquals(app.luma.gallery.edit.CropRule.entries.toSet(), ideas.map { it.rule }.toSet()) }
        assertTrue(many.getValue(1f).size >= 4)
    }

    @Test fun replacingKeepsTheOriginalFirst() {
        val steps = ArrayList<String>()
        OriginalRules.keepFirst(true, { steps += "keep" }) { steps += "write" }
        assertEquals(listOf("keep", "write"), steps)
        steps.clear()
        assertTrue(runCatching { OriginalRules.keepFirst(true, { error("disk full") }) { steps += "write" } }.isFailure)
        assertTrue(steps.isEmpty())                                                 // nothing written if keeping failed
        OriginalRules.keepFirst(false, { steps += "keep" }) { steps += "write" }
        assertEquals(listOf("write"), steps)
    }

    @Test fun updatingFromOneZeroKeepsAsking() {
        assertEquals(SaveMode.ASK, SaveMode.migrate(null, updated = true))          // 1.0 asked each time: still asks
        assertNull(SaveMode.migrate(null, updated = false))                          // new install: copy
        assertNull(SaveMode.migrate("REPLACE", updated = true))                      // a choice made stays
    }

    @Test fun editsAreSavedAsACopyUntilChosenOtherwise() {
        assertEquals(SaveMode.COPY, SaveMode.read(null))
        assertNull(SaveMode.read(SaveMode.ASK))
        assertEquals(SaveMode.REPLACE, SaveMode.read("REPLACE"))
    }
}
