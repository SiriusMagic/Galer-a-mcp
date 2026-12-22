package app.luma.gallery.data

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Environment
import android.util.Size
import androidx.core.graphics.scale
import app.luma.gallery.edit.CollageLayout
import app.luma.gallery.edit.EditOp
import app.luma.gallery.edit.Gif
import app.luma.gallery.edit.Pt
import app.luma.gallery.edit.Render
import app.luma.gallery.edit.ScanMode
import app.luma.gallery.edit.Watermarks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * New files Luma makes from the person's photos and videos: collages, scans, GIFs, cut videos, the video inside a
 * motion photo and edits asked by an AI. Originals are only read. Used by the screens and by the MCP tools alike;
 * each returns the new item's Uri, or null when it could not be made.
 */
class Maker(private val context: Context, private val writer: MediaWriter) {
    private val resolver = context.contentResolver

    suspend fun collage(items: List<Media>, layout: CollageLayout, background: Int = -1): Uri? = withContext(Dispatchers.IO) {
        val photos = items.filterNot { it.isVideo }.take(layout.count)
        if (photos.size < 2) return@withContext null
        val bitmaps = photos.mapNotNull { runCatching { Render.load(resolver, it.uri, 1600) }.getOrNull() }
        if (bitmaps.size != photos.size) return@withContext null
        val out = Render.collage(bitmaps, layout, background = background)
        writer.saveJpeg(out, "Collage " + stamp(), "Collages")
    }

    /** One JPEG per page in Pictures/Escaneos, or one PDF with all the pages ([pdf]). [corners] null: guessed. */
    suspend fun scan(items: List<Media>, mode: ScanMode, pdf: Boolean, corners: List<List<Pt>>? = null): List<Uri> = withContext(Dispatchers.IO) {
        val photos = items.filterNot { it.isVideo }
        fun page(i: Int): Bitmap {
            val src = Render.load(resolver, photos[i].uri)
            return Render.scan(src, corners?.getOrNull(i)?.takeIf { it.size == 4 } ?: Render.guessCorners(src), mode) ?: src
        }
        if (photos.isEmpty()) return@withContext emptyList()
        if (pdf) listOfNotNull(writer.pdf(photos.size, "Escaneo " + stamp(), ::page))
        else photos.indices.mapNotNull { i -> runCatching { writer.saveJpeg(page(i), "Escaneo " + stamp() + " " + (i + 1), "Escaneos") }.getOrNull() }
    }

    /** The part [startMs]..[endMs] of a video (at most 5 s) as an endless GIF of up to 360 px, in Pictures/GIF. */
    suspend fun gif(item: Media, startMs: Long, endMs: Long): Uri? = withContext(Dispatchers.IO) {
        if (!item.isVideo) return@withContext null
        val r = MediaMetadataRetriever()
        try {
            resolver.openFileDescriptor(item.uri, "r")?.use { r.setDataSource(it.fileDescriptor) } ?: return@withContext null
            var w = 0; var h = 0
            val frames = Gif.frameTimes(startMs, endMs).mapNotNull { t ->
                val f = r.getScaledFrameAtTime(t * 1000, MediaMetadataRetriever.OPTION_CLOSEST, 360, 360) ?: return@mapNotNull null
                if (w == 0) { w = f.width; h = f.height }
                val sized = if (f.width == w && f.height == h) f else f.scale(w, h)
                Render.pixels(sized)
            }
            if (frames.isEmpty()) return@withContext null
            val bytes = Gif.encode(frames, w, h)
            writer.create(Library.safeName(item.name.substringBeforeLast('.')) + " GIF.gif", "image/gif", Environment.DIRECTORY_PICTURES + "/GIF") { it.write(bytes) }
        } catch (_: Exception) { null } finally { r.release() }
    }

    /** The part [startMs]..[endMs] as a new MP4 in Movies/Luma (no re-encoding). */
    suspend fun trim(item: Media, startMs: Long, endMs: Long): Uri? = withContext(Dispatchers.IO) {
        if (!item.isVideo) return@withContext null
        val (s, e) = TrimRules.clamp(startMs, endMs, item.durationMs.takeIf { it > 0 } ?: endMs)
        val temp = File.createTempFile("trim", ".mp4", context.cacheDir)
        try {
            if (!VideoCutter.cut(resolver, item.uri, s, e, temp)) return@withContext null
            writer.create(Library.safeName(item.name.substringBeforeLast('.')) + " recorte.mp4", "video/mp4", Environment.DIRECTORY_MOVIES + "/Luma") { out ->
                temp.inputStream().use { it.copyTo(out) }
            }
        } finally { temp.delete() }
    }

    /** The video kept inside a motion photo, as an MP4 in Movies/Luma; null when the photo has none. */
    suspend fun motionVideo(item: Media): Uri? = withContext(Dispatchers.IO) {
        if (item.isVideo || item.size > 60L * 1024 * 1024) return@withContext null
        val bytes = runCatching { resolver.openInputStream(item.uri)?.use { it.readBytes() } }.getOrNull() ?: return@withContext null
        val start = MotionPhoto.videoStart(bytes) ?: return@withContext null
        writer.create(Library.safeName(item.name.substringBeforeLast('.')) + " movimiento.mp4", "video/mp4", Environment.DIRECTORY_MOVIES + "/Luma") {
            it.write(bytes, start, bytes.size - start)
        }
    }

    /** [ops] in order on a copy of [item] saved next to it («… editada»). Returns the folder, as «Editar» does. */
    suspend fun edit(item: Media, ops: List<EditOp>): String? = withContext(Dispatchers.IO) {
        if (item.isVideo) return@withContext null
        var p = runCatching { Render.load(resolver, item.uri) }.getOrNull() ?: return@withContext null
        ops.forEach { op ->
            p = when (op) {
                is EditOp.Colors -> Render.adjust(p, op.adjust, op.filter, op.strength)
                is EditOp.Straighten -> Render.straighten(p, op.degrees)
                is EditOp.Turn -> Render.crop(p, app.luma.gallery.edit.Box.FULL, op.quarterTurns, op.flip)
                is EditOp.Crop -> Render.crop(p, op.box, 0, false)
                is EditOp.Watermark -> Watermarks.words(op.mark, item.takenAt, place = if (op.mark.withPlace) placeOf(item) else null)?.let { words ->
                    val base = p; Render.on(base) { c, w, h -> Render.watermark(c, op.mark, words, w, h) }
                } ?: p
                EditOp.Enhance -> Render.enhance(p)
                EditOp.Sharpen -> Render.sharpen(p)
                is EditOp.Erase -> Render.fillBoxes(p, op.boxes, op.polygons)
                is EditOp.Blur -> Render.bokeh(p, op.f, if (op.focus == null) Render.faces(p) else emptyList(), op.focus)
                is EditOp.Mosaic -> Render.mosaicBoxes(p, op.boxes, op.style, op.color)
                is EditOp.Text -> { val base = p; Render.on(base) { c, w, h -> Render.texts(c, listOf(op.item), w, h) } }
                EditOp.Upscale -> Render.upscale(p)
                is EditOp.Expand -> Render.expand(p, op.ratio)
            }
        }
        writer.saveEdited(item, p)
    }

    /** Where [item] was taken, as coordinates text (only with the person's location permission), or null. */
    fun placeOf(item: Media): String? =
        ExifReader.read(resolver, item.uri, app.luma.gallery.MediaAccess.location(context))?.takeIf { it.hasLocation }
            ?.let { ExifText.coordinates(it.latitude!!, it.longitude!!, digits = 3) }

    /** A small copy for previews (collage, scanner). */
    fun thumbnail(item: Media, side: Int = 900): Bitmap? = runCatching { resolver.loadThumbnail(item.uri, Size(side, side), null) }.getOrNull()

    private fun stamp() = java.time.LocalDateTime.now().toString().take(19).replace(':', '-').replace('T', ' ')
}
