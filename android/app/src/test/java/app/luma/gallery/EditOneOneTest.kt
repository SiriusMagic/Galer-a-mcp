package app.luma.gallery

import android.graphics.Bitmap
import app.luma.gallery.edit.Adjust
import app.luma.gallery.edit.AdjustKind
import app.luma.gallery.edit.Aspect
import app.luma.gallery.edit.Box
import app.luma.gallery.edit.EditOp
import app.luma.gallery.edit.EditOps
import app.luma.gallery.edit.Filter
import app.luma.gallery.edit.MosaicStyle
import app.luma.gallery.edit.Pt
import app.luma.gallery.edit.Render
import app.luma.gallery.edit.TextItem
import app.luma.gallery.edit.TextTemplate
import app.luma.gallery.edit.Tool
import app.luma.gallery.ui.edit.BlurMode
import app.luma.gallery.ui.edit.EditorState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Luma 1.1 in the editor: the new sections and buttons, what Arka may ask, and the Canvas side of the math. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class EditOneOneTest {
    private fun editor() = EditorState(CoroutineScope(Dispatchers.Unconfined), Dispatchers.Unconfined)
    private fun photo(w: Int = 200, h: Int = 100) = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
        for (y in 0 until h) for (x in 0 until w) setPixel(x, y, if ((x / 8 + y / 8) % 2 == 0) 0xFF202020.toInt() else 0xFFE0E0E0.toInt())
    }
    private fun parse(vararg o: JSONObject) = EditOps.parse(JSONArray().apply { o.forEach { put(it) } })
    private fun bad(o: JSONObject) = runCatching { parse(o) }.exceptionOrNull()?.message.orEmpty()

    @Test fun arkaCanAskForEveryNewEdit() {
        val ops = parse(
            JSONObject().put("op", "adjust").put("exposure", 0.3).put("vignette", 0.5).put("brightness", -0.2),
            JSONObject().put("op", "filter").put("name", "noir").put("strength", 0.4),
            JSONObject().put("op", "auto_adjust").put("strength", 0.7),
            JSONObject().put("op", "straighten").put("degrees", -12.5),
            JSONObject().put("op", "blur_background").put("f_number", 1.4).put("x", 0.4).put("y", 0.5),
            JSONObject().put("op", "mosaic").put("style", "stripes").put("color", "#00ff00")
                .put("boxes", JSONArray().put(JSONObject().put("left", .1).put("top", .1).put("right", .3).put("bottom", .3))),
            JSONObject().put("op", "text").put("text", "Hola").put("template", "box").put("italic", true).put("x", .5).put("y", .9),
            JSONObject().put("op", "erase_mask").put("polygons", JSONArray().put(JSONArray()
                .put(JSONObject().put("x", .1).put("y", .1)).put(JSONObject().put("x", .2).put("y", .1)).put(JSONObject().put("x", .15).put("y", .2)))),
            JSONObject().put("op", "watermark").put("content", "date").put("with_place", true))
        assertEquals(Adjust(brightness = -0.2f, exposure = 0.3f, vignette = 0.5f), (ops[0] as EditOp.Colors).adjust)
        assertEquals(EditOp.Colors(Filter.NOIR, strength = 0.4f), ops[1])
        assertEquals(0.7f, (ops[2] as EditOp.Colors).adjust.auto)
        assertEquals(EditOp.Straighten(-12.5f), ops[3])
        assertEquals(EditOp.Blur(1.4f, Pt(0.4f, 0.5f)), ops[4])
        assertEquals(MosaicStyle.STRIPES, (ops[5] as EditOp.Mosaic).style); assertEquals(0xFF00FF00, (ops[5] as EditOp.Mosaic).color)
        val text = (ops[6] as EditOp.Text).item
        assertEquals(TextTemplate.BOX, text.template); assertTrue(text.italic); assertEquals(Pt(0.5f, 0.9f), text.at)
        assertEquals(1, (ops[7] as EditOp.Erase).polygons.size)
        assertTrue((ops[8] as EditOp.Watermark).mark.withPlace)
        assertNull((parse(JSONObject().put("op", "blur_background"))[0] as EditOp.Blur).focus)
    }

    @Test fun badAsksSayWhatIsWrong() {
        assertTrue(bad(JSONObject().put("op", "adjust").put("vignette", -0.5)).contains("vignette is 0..1"))
        assertTrue(bad(JSONObject().put("op", "adjust").put("glow", 0.5)).contains("Unknown adjust"))
        assertTrue(bad(JSONObject().put("op", "filter").put("name", "mono").put("strength", 2)).contains("strength"))
        assertTrue(bad(JSONObject().put("op", "straighten").put("degrees", 60)).contains("-45..45"))
        assertTrue(bad(JSONObject().put("op", "straighten")).contains("degrees"))
        assertTrue(bad(JSONObject().put("op", "blur_background").put("f_number", 0.5)).contains("f_number"))
        assertTrue(bad(JSONObject().put("op", "mosaic").put("style", "lava")
            .put("boxes", JSONArray().put(JSONObject().put("left", .1).put("top", .1).put("right", .3).put("bottom", .3)))).contains("style"))
        assertTrue(bad(JSONObject().put("op", "text").put("text", " ")).contains("text"))
        assertTrue(bad(JSONObject().put("op", "text").put("text", "a").put("color", "red")).contains("#RRGGBB"))
        assertTrue(bad(JSONObject().put("op", "erase_mask")).contains("boxes and/or polygons"))
        assertTrue(bad(JSONObject().put("op", "erase_mask").put("polygons", JSONArray().put(JSONArray()
            .put(JSONObject().put("x", 0).put("y", 0)).put(JSONObject().put("x", 1).put("y", 0)).put(JSONObject().put("x", 0).put("y", 1))))).contains("quarter"))
        assertEquals(AdjustKind.entries.size, EditOps.adjustRanges().size)
    }

    @Test fun renderStraightensBlursMosaicsAndWrites() {
        val p = photo()
        val turned = Render.straighten(p, 10f)
        assertEquals(p.width, turned.width); assertEquals(p.height, turned.height)
        assertSame(p, Render.straighten(p, 0f))
        val blurred = Render.bokeh(p, 1f, emptyList(), Pt(0.5f, 0.5f))
        assertEquals(p.getPixel(100, 50), blurred.getPixel(100, 50))               // the focus stays sharp
        assertTrue(blurred.getPixel(4, 4) != p.getPixel(4, 4))                       // the corner is blurred
        val tiled = Render.mosaicBoxes(p, listOf(Box(0f, 0f, 0.5f, 1f)), MosaicStyle.CHECKS, 0xFFFF0000)
        assertEquals(p.getPixel(150, 50), tiled.getPixel(150, 50))
        TextTemplate.entries.forEach { t ->
            val written = Render.on(p) { c, w, h -> Render.texts(c, listOf(TextItem("Luma", 0xFFFFFFFF, 0.2f, Pt(0.5f, 0.5f), template = t)), w, h) }
            assertEquals(p.width, written.width)
        }
        val adjusted = Render.adjust(p, Adjust(vignette = 1f, auto = 1f))
        assertTrue(adjusted.getPixel(0, 0) != p.getPixel(0, 0))
        assertTrue(Render.faces(p).isEmpty())                                       // no face in a checkerboard
    }

    @Test fun compareRestoreAndFilterStrength() {
        val e = editor(); val original = photo(); e.start(original)
        e.open(Tool.FILTERS); e.filter = Filter.MONO; e.strength = 0f; e.apply()
        assertFalse(e.changed)                                                      // strength 0 changes nothing
        e.open(Tool.FILTERS); e.filter = Filter.NOIR; e.strength = 0.5f
        assertNotNull(e.previewMatrix); e.apply()
        assertTrue(e.changed)
        e.comparing = true; assertSame(original, e.original)
        e.restoreOriginal()
        assertSame(original, e.picture); assertEquals(2, e.history.size)            // restoring can be undone
        e.undo(); assertTrue(e.picture !== original)
    }

    @Test fun straightenCropKeepsShape() {
        val e = editor(); e.start(photo())
        e.open(Tool.CROP); e.straightenTo(60f); assertEquals(45f, e.straighten)
        e.straightenTo(8f); e.chooseAspect(Aspect.R3_2); e.apply()
        assertEquals(1.5f, e.picture!!.width.toFloat() / e.picture!!.height, 0.03f)
        e.open(Tool.CROP); e.chooseAspect(Aspect.ORIGINAL); e.dragCorner(2, Pt(0.5f, 0.5f))
        val photoShape = e.picture!!.width.toFloat() / e.picture!!.height
        assertTrue(e.frame.width < 1f)                                              // it got smaller…
        assertEquals(photoShape, e.frame.width * e.picture!!.width / (e.frame.height * e.picture!!.height), 0.05f)   // …keeping the photo's shape
    }

    @Test fun adjustPreviewBlurEraseMosaicAndText() {
        val e = editor(); e.start(photo())
        e.open(Tool.ADJUST); e.adjustKind = AdjustKind.BRIGHTNESS; e.setAdjust(0.3f)
        assertNull(e.preview)                                                       // a colour matrix: drawn on the fly
        e.adjustKind = AdjustKind.VIGNETTE; e.setAdjust(0.8f)
        assertNotNull(e.preview); e.apply(); assertEquals(1, e.history.size)

        e.open(Tool.BLUR); assertNotNull(e.preview)
        e.setF(16f); e.blurMode = BlurMode.PAINT; e.down(Pt(0.1f, 0.1f)); e.drag(Pt(0.2f, 0.2f)); e.up()
        assertEquals(1, e.strokes.size); e.apply(); assertEquals(2, e.history.size)

        e.open(Tool.ERASE); e.lassoMode = true
        e.down(Pt(0.1f, 0.1f)); e.drag(Pt(0.3f, 0.1f)); e.drag(Pt(0.2f, 0.3f)); e.up()
        assertEquals(1, e.lassos.size); e.apply(); assertEquals(3, e.history.size)

        e.open(Tool.MOSAIC); e.mosaicStyle = MosaicStyle.BLUR
        e.down(Pt(0.1f, 0.5f)); e.drag(Pt(0.6f, 0.5f)); e.up()
        e.erasing = true; e.down(Pt(0.3f, 0.5f)); e.drag(Pt(0.31f, 0.5f)); e.up()
        assertTrue(e.strokes.isEmpty())                                             // the eraser took it away
        e.apply(); assertEquals(3, e.history.size)

        e.open(Tool.TEXT); e.addText("Hola"); e.styleText(italic = true, template = TextTemplate.GLOW)
        assertTrue(e.texts.single().italic); assertEquals(TextTemplate.GLOW, e.texts.single().template)
        e.apply(); assertEquals(4, e.history.size)
    }
}
