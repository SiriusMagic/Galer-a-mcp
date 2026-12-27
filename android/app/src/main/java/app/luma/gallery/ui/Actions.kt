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
    /**
     * Renombrar, Fusionar and «Quitar solo el álbum»: the items of album [String] move to another (null: out of any
     * album) after Android asks; the album's cover, order and «Otros» follow.
     */
    val moveAlbum: (String, List<Media>, String?) -> Unit = { _, _, _ -> },
    /** Into the vault (Android asks before deleting the originals). */
    val hide: (List<Media>) -> Unit = {},
    /** «Crear PDF» with the pages in order (true when made). */
    val pdf: suspend (List<Media>) -> Boolean = { false },
    /** Asks for the phone's lock, then opens the vault. */
    val openVault: () -> Unit = {},
    /** The rescue code: written down, typed back, and shown again. */
    val codeWritten: () -> Unit = {},
    val rescueVault: (String) -> Unit = {},
    val showCode: () -> Unit = {},
    /** The small picture of a hidden item. */
    val hiddenPicture: suspend (app.luma.gallery.data.Hidden) -> android.graphics.Bitmap? = { null },
    val unhide: (List<app.luma.gallery.data.Hidden>) -> Unit = {},
    val eraseHidden: (List<app.luma.gallery.data.Hidden>) -> Unit = {},
    /** Detalles: what the camera wrote in a photo. */
    val exif: suspend (Media) -> app.luma.gallery.data.ExifFacts? = { null },
    /** Lugares: whether Android shows the photos' GPS, asking for it, and reading it (progress: done, total). */
    val hasLocation: () -> Boolean = { false },
    val askLocation: () -> Unit = {},
    val findPlaces: suspend ((Int, Int) -> Unit) -> Map<String, Pair<Double, Double>?> = { emptyMap() },
    /** «Duplicadas y parecidas»: reads the photos not read yet (progress: done, total) and says which are the same or look alike. */
    val findTwins: suspend ((Int, Int) -> Unit) -> List<app.luma.gallery.data.Twin> = { emptyList() },
    /** «Buscar por lo que se ve»: the photos that fit the phrase (null: the add-on did not answer), starting or stopping to read them. */
    val searchSeen: suspend (String) -> List<Media>? = { emptyList() },
    val readSeen: (Boolean) -> Unit = {},
    val hideSight: () -> Unit = {},
    /** The Tienda, where the add-on is (null: not installed). */
    val openStore: (() -> Unit)? = null,
    /** A small copy for previews (collage, scanner). */
    val preview: suspend (Media, Int) -> android.graphics.Bitmap? = { _, _ -> null },
    /** New files (the originals are only read); each says on screen whether it worked. */
    val collage: suspend (List<Media>, app.luma.gallery.edit.CollageLayout, Int) -> Boolean = { _, _, _ -> false },
    val scan: suspend (List<Media>, List<List<app.luma.gallery.edit.Pt>>, app.luma.gallery.edit.ScanMode, Boolean) -> Boolean = { _, _, _, _ -> false },
    val trim: suspend (Media, Long, Long) -> Boolean = { _, _, _ -> false },
    val gif: suspend (Media, Long, Long) -> Boolean = { _, _, _ -> false },
    val motionVideo: (Media) -> Unit = {},
    /** Whether a photo keeps a video inside (motion photo): editing it saves a still. */
    val isMotion: suspend (Media) -> Boolean = { false },
    /** «Quitar movimiento»: a still copy, or the original replaced (as Ajustes › Cómo guardar says; Android asks). */
    val motionOff: (Media) -> Unit = {},
    /** «Restaurar original»: whether Luma kept the original before an edit replaced it, and putting it back (Android asks). */
    val hasOriginal: (Media) -> Boolean = { false },
    val restoreOriginal: (Media) -> Unit = {},
    /** Where a photo was taken, as coordinates (for the watermark), or null. */
    val placeOf: suspend (Media) -> String? = { null },
    /** «Leer código QR»: its text, or null when the photo has none. Opening and copying what it says. */
    val readQr: suspend (Media) -> String? = { null },
    val openUri: (String) -> Unit = {},
    val copyText: (String) -> Unit = {},
    /** Ajustes › «Widget Foto destacada». */
    val widgetOn: () -> Boolean = { true },
    val setWidgetOn: (Boolean) -> Unit = {},
    /** Modo MCP: opens Arka, where it is turned on. */
    val openArka: () -> Unit = {},
)
