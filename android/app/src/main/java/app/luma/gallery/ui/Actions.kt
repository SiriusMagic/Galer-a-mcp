package app.luma.gallery.ui

import app.luma.gallery.data.Media

/** What needs Android (other apps, system confirmations, background work); the screens only call these. */
class GalleryActions(
    val share: (List<Media>) -> Unit = {},
    /** Moves to «Eliminado recientemente» (Android asks first); null before Android 11. */
    val trash: ((List<Media>) -> Unit)? = null,
    val restore: (List<Media>) -> Unit = {},
    val deleteForever: (List<Media>) -> Unit = {},
    /** Videos: edit in another app. Photos open Luma's own editor. */
    val edit: (Media) -> Unit = {},
    /** The editor: the photo ready to edit (null if it cannot be read), and saving a copy (true when saved). */
    val loadEdit: suspend (Media) -> android.graphics.Bitmap? = { null },
    val saveEdit: suspend (Media, android.graphics.Bitmap, app.luma.gallery.data.SaveMode) -> Boolean = { _, _, _ -> false },
    /** «Cómo guardar» remembered (null: ask). */
    val saveMode: () -> app.luma.gallery.data.SaveMode? = { null },
    val setSaveMode: (app.luma.gallery.data.SaveMode?) -> Unit = {},
    val wallpaper: (Media) -> Unit = {},
    val copyClipboard: (Media) -> Unit = {},
    val openWith: (Media) -> Unit = {},
    val move: (List<Media>, String) -> Unit = { _, _ -> },
    val copy: (List<Media>, String) -> Unit = { _, _ -> },
    /** Into the vault (Android asks before deleting the originals). */
    val hide: (List<Media>) -> Unit = {},
    val pdf: (List<Media>) -> Unit = {},
    /** Asks for the phone's lock, then opens the vault. */
    val openVault: () -> Unit = {},
    val unhide: (List<app.luma.gallery.data.Hidden>) -> Unit = {},
    val eraseHidden: (List<app.luma.gallery.data.Hidden>) -> Unit = {},
    /** Detalles: what the camera wrote in a photo. */
    val exif: suspend (Media) -> app.luma.gallery.data.ExifFacts? = { null },
    /** Lugares: whether Android shows the photos' GPS, asking for it, and reading it (progress: done, total). */
    val hasLocation: () -> Boolean = { false },
    val askLocation: () -> Unit = {},
    val findPlaces: suspend ((Int, Int) -> Unit) -> Map<String, Pair<Double, Double>?> = { emptyMap() },
    /** A small copy for previews (collage, scanner). */
    val preview: suspend (Media, Int) -> android.graphics.Bitmap? = { _, _ -> null },
    /** New files (the originals are only read); each says on screen whether it worked. */
    val collage: suspend (List<Media>, app.luma.gallery.edit.CollageLayout, Int) -> Boolean = { _, _, _ -> false },
    val scan: suspend (List<Media>, List<List<app.luma.gallery.edit.Pt>>, app.luma.gallery.edit.ScanMode, Boolean) -> Boolean = { _, _, _, _ -> false },
    val trim: suspend (Media, Long, Long) -> Boolean = { _, _, _ -> false },
    val gif: suspend (Media, Long, Long) -> Boolean = { _, _, _ -> false },
    val motionVideo: (Media) -> Unit = {},
    /** Modo MCP: opens Arka, where it is turned on. */
    val openArka: () -> Unit = {},
)
