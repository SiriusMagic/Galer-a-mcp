package app.luma.gallery.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.util.Size
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Everything that writes to the phone's photos. New files (copies, PDFs, restored items) go through MediaStore, which
 * needs no permission; moving someone else's file needs Android's write confirmation first (asked by the screen).
 */
class MediaWriter(private val context: Context, private val mark: String = "", private val newPdf: () -> PdfSink = { AndroidPdf() }) {
    private val resolver = context.contentResolver

    /** A new file's name with [mark] before its extension (« · Arka» when an AI asked for it). */
    private fun marked(name: String) = if (mark.isEmpty()) name else name.substringBeforeLast('.') + mark + "." + name.substringAfterLast('.')

    /** Albums are folders: «Viajes» is Pictures/Viajes (or Movies/Viajes for videos). */
    fun folderFor(album: String, video: Boolean) =
        (if (video) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES) + "/" + Library.safeName(album)

    /** Copies into [album]; returns how many were copied. */
    suspend fun copy(items: List<Media>, album: String): Int = withContext(Dispatchers.IO) {
        items.count { item -> runCatching { insertFrom(item.uri, item.name, mime(item), folderFor(album, item.isVideo)) }.isSuccess }
    }

    /** Moves into [album] (Android already confirmed write access to [items]); null [album] takes them out of any album. */
    suspend fun move(items: List<Media>, album: String?): Int = withContext(Dispatchers.IO) {
        items.count { item ->
            runCatching {
                resolver.update(item.uri, ContentValues().apply {
                    put(MediaStore.MediaColumns.RELATIVE_PATH, (if (album == null) rootFor(item.isVideo) else folderFor(album, item.isVideo)) + "/")
                }, null, null) > 0
            }.getOrDefault(false)
        }
    }

    /** «Quitar solo el álbum»: where its items go, Pictures (or Movies) itself, out of any album folder. */
    fun rootFor(video: Boolean): String = if (video) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES

    /**
     * «Quitar movimiento»: the motion photo [item] without its video, as a copy («… sin movimiento.jpg» next to it)
     * or, with [replace] (Android already confirmed), over the original. False when it has no video.
     */
    suspend fun still(item: Media, replace: Boolean): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val bytes = resolver.openInputStream(item.uri)?.use { it.readBytes() } ?: return@runCatching false
            val still = MotionPhoto.still(bytes) ?: return@runCatching false
            if (replace) {
                // The motion photo as it was is kept first, so «Restaurar original» brings it back with its video.
                OriginalRules.keepFirst(replace = true, keep = { originals.keep(item.key, bytes) }) {
                    resolver.openOutputStream(item.uri, "wt").use { requireNotNull(it).write(still) }
                }
                true
            }
            else create(Library.safeName(item.name.substringBeforeLast('.')) + " sin movimiento.jpg", "image/jpeg", folderOf(item)) { it.write(still) } != null
        }.getOrDefault(false)
    }

    /** The folder [item] is in (for copies made next to it), Pictures/Luma when it can't be read or written to. */
    private fun folderOf(item: Media): String = runCatching {
        resolver.query(item.uri, arrayOf(MediaStore.MediaColumns.RELATIVE_PATH), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0)?.trimEnd('/') else null
        }
    }.getOrNull()?.takeIf { it.startsWith(Environment.DIRECTORY_DCIM) || it.startsWith(Environment.DIRECTORY_PICTURES) }
        ?: (Environment.DIRECTORY_PICTURES + "/Luma")

    /**
     * One PDF with one photo per page (A4, fitted), in the given order, saved in Documents/Luma; videos are skipped and
     * at most [PdfPages.MAX] pages. Returns its Uri.
     */
    suspend fun exportPdf(items: List<Media>, name: String): Uri? {
        val photos = PdfPages.pick(items).ifEmpty { return null }
        return pdf(photos.size, name) { resolver.loadThumbnail(photos[it].uri, Size(1600, 1600), null) }
    }

    /** One PDF of [count] pages, page i drawn from [page](i) (A4, fitted), in Documents/Luma. */
    suspend fun pdf(count: Int, name: String, page: (Int) -> Bitmap): Uri? = withContext(Dispatchers.IO) {
        val pdf = newPdf()
        try {
            for (index in 0 until count) {
                val bitmap = page(index)
                pdf.page(index + 1, bitmap, fit(bitmap.width, bitmap.height))
            }
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, marked("${Library.safeName(name)}.pdf"))
                put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOCUMENTS + "/Luma")
            }
            val uri = resolver.insert(MediaStore.Files.getContentUri("external"), values) ?: return@withContext null
            resolver.openOutputStream(uri)?.use(pdf::writeTo)
            uri
        } finally { pdf.close() }
    }

    /** Writes [source] as a new MediaStore item in [folder]; used by copy. */
    fun insertFrom(source: Uri, name: String, mime: String, folder: String): Uri = insert(name, mime, folder) { target ->
        resolver.openInputStream(source).use { input -> resolver.openOutputStream(target).use { output -> requireNotNull(input).copyTo(requireNotNull(output)) } }
    }

    /** A new MediaStore item in [folder], seen by other apps only once [write] ends well; if it fails, nothing is left. */
    fun insert(name: String, mime: String, folder: String, write: (Uri) -> Unit): Uri {
        val video = mime.startsWith("video")
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name); put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, "$folder/"); put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val collection = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val target = requireNotNull(resolver.insert(collection, values)) { "insert refused" }
        try {
            write(target)
            resolver.update(target, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            return target
        } catch (e: Exception) { resolver.delete(target, null, null); throw e }
    }

    /**
     * «Editar › Guardar»: [picture] as a new JPEG next to [original] (same folder), named «… editada». The original is
     * never touched. Returns the new item's folder, or null if it could not be written.
     */
    suspend fun saveEdited(original: Media, picture: Bitmap): String? = withContext(Dispatchers.IO) {
        val folder = folderOf(original)
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, marked(Library.editedName(original.name)))
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "$folder/"); put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val target = runCatching { resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) }.getOrNull() ?: return@withContext null
        runCatching {
            resolver.openOutputStream(target).use { out -> check(picture.compress(Bitmap.CompressFormat.JPEG, 95, requireNotNull(out))) }
            resolver.update(target, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            folder.substringAfterLast('/')
        }.getOrElse { resolver.delete(target, null, null); null }
    }

    /**
     * A new file made by Luma (collage, scan, GIF, cut video, extracted video) in [folder] (e.g. «Pictures/Collages»),
     * written by [write]. Returns its Uri, or null (and nothing left behind) if it failed.
     */
    suspend fun create(name: String, mime: String, folder: String, write: (java.io.OutputStream) -> Unit): Uri? = withContext(Dispatchers.IO) {
        val collection = when {
            mime.startsWith("video") -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            mime.startsWith("image") -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            else -> MediaStore.Files.getContentUri("external")
        }
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, marked(name)); put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, "$folder/"); put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val target = runCatching { resolver.insert(collection, values) }.getOrNull() ?: return@withContext null
        runCatching {
            resolver.openOutputStream(target).use { write(requireNotNull(it)) }
            resolver.update(target, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            target
        }.getOrElse { resolver.delete(target, null, null); null }
    }

    /** A picture made by Luma as a JPEG in Pictures/[album]. */
    suspend fun saveJpeg(picture: Bitmap, name: String, album: String): Uri? =
        create(Library.safeName(name) + ".jpg", "image/jpeg", Environment.DIRECTORY_PICTURES + "/" + album) {
            check(picture.compress(Bitmap.CompressFormat.JPEG, 94, it))
        }

    /**
     * «Reemplazar original»: [picture] written over [original] (Android already confirmed write access). Only JPEG
     * originals are replaced, so the file's type never lies; false for any other.
     */
    suspend fun overwrite(original: Media, picture: Bitmap): Boolean = withContext(Dispatchers.IO) {
        if (mime(original) != "image/jpeg") return@withContext false
        runCatching {
            // The photo as it was is kept first, so «Restaurar original» can bring it back.
            val before = requireNotNull(resolver.openInputStream(original.uri)).use { it.readBytes() }
            OriginalRules.keepFirst(replace = true, keep = { originals.keep(original.key, before) }) {
                resolver.openOutputStream(original.uri, "wt").use { check(picture.compress(Bitmap.CompressFormat.JPEG, 95, requireNotNull(it))) }
            }
            resolver.update(original.uri, ContentValues().apply {
                put(MediaStore.MediaColumns.WIDTH, picture.width); put(MediaStore.MediaColumns.HEIGHT, picture.height)
            }, null, null)
            true
        }.getOrDefault(false)
    }

    /**
     * «Restaurar original»: the bytes kept before Luma's first replace written back over [item] (Android already
     * confirmed write access); then they are forgotten. False when there is nothing kept or it failed.
     */
    suspend fun restoreOriginal(item: Media): Boolean = withContext(Dispatchers.IO) {
        val bytes = originals.read(item.key) ?: return@withContext false
        runCatching {
            resolver.openOutputStream(item.uri, "wt").use { requireNotNull(it).write(bytes) }
            val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth > 0) resolver.update(item.uri, ContentValues().apply {
                put(MediaStore.MediaColumns.WIDTH, bounds.outWidth); put(MediaStore.MediaColumns.HEIGHT, bounds.outHeight)
            }, null, null)
            originals.forget(item.key)
            true
        }.getOrDefault(false)
    }

    val originals = Originals(context)

    fun mime(item: Media): String = resolver.getType(item.uri) ?: if (item.isVideo) "video/mp4" else "image/jpeg"

    companion object {
        const val A4_W = 595; const val A4_H = 842; const val MARGIN = 24

        /** Where a [width]×[height] photo goes on an A4 page: as big as fits inside the margins, centred (left, top, right, bottom). */
        fun fit(width: Int, height: Int): Rect {
            val w = A4_W - 2 * MARGIN; val h = A4_H - 2 * MARGIN
            val scale = minOf(w.toFloat() / width, h.toFloat() / height)
            val bw = (width * scale).toInt(); val bh = (height * scale).toInt()
            val left = MARGIN + (w - bw) / 2; val top = MARGIN + (h - bh) / 2
            return Rect(left, top, left + bw, top + bh)
        }
    }
}

/** Where the pages of a PDF go: Android's [PdfDocument] on the phone (tests give a fake: Robolectric has no PDF engine). */
interface PdfSink {
    /** Page [number] (from 1), A4, with [bitmap] drawn in [box]. */
    fun page(number: Int, bitmap: Bitmap, box: Rect)
    fun writeTo(out: java.io.OutputStream)
    fun close()
}

class AndroidPdf : PdfSink {
    private val doc = PdfDocument()
    override fun page(number: Int, bitmap: Bitmap, box: Rect) {
        val sheet = doc.startPage(PdfDocument.PageInfo.Builder(MediaWriter.A4_W, MediaWriter.A4_H, number).create())
        sheet.canvas.drawBitmap(bitmap, null, box, null)
        doc.finishPage(sheet)
    }
    override fun writeTo(out: java.io.OutputStream) = doc.writeTo(out)
    override fun close() = doc.close()
}
