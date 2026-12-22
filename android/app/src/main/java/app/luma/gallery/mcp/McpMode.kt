package app.luma.gallery.mcp

import android.content.Context
import androidx.core.content.edit
import app.luma.gallery.BuildConfig
import app.luma.gallery.MediaAccess
import app.luma.gallery.data.AlbumPrefs
import app.luma.gallery.data.AlbumSettings
import app.luma.gallery.data.ExifReader
import app.luma.gallery.data.Favorites
import app.luma.gallery.data.Maker
import app.luma.gallery.data.Media
import app.luma.gallery.data.MediaStoreSource
import app.luma.gallery.data.MediaWriter
import app.luma.gallery.data.PlaceIndex

/**
 * This app's tools for Arka (Gateway Hub), answered on the phone over Android IPC only (FAMILIA.md §3): no server, port,
 * relay or stored token. [HubLinkProvider] (module `familia` › hub) checks it is Arka, the switch and the signature.
 */
object McpMode {
    /** Called when an AI changed favorites, so the screen shows it. */
    var onFavorites: (Set<String>) -> Unit = {}

    private var prefs: android.content.SharedPreferences? = null
    /** The handler's key, made fresh in memory each start: it never leaves the app (Arka is checked by `familia` › hub). */
    private val token = Token(Token.secret())
    val loaded get() = prefs != null

    fun load(context: Context) {
        if (prefs != null) return
        val app = context.applicationContext
        val p = app.getSharedPreferences("mcp", Context.MODE_PRIVATE)
        prefs = p
        // The old Modo MCP kept a hub token, the relay key and the device id here: gone with it.
        p.edit { listOf("arka", "relay", "device", "redirect", "tokens", "enabled").forEach(::remove) }
        data = AppData(app)
    }

    private var data: GalleryData? = null

    /** One JSON-RPC request from Arka (through [HubLinkProvider]). Null before [load]. */
    fun local(body: String): String? {
        val d = data ?: return null
        return kotlinx.coroutines.runBlocking {
            McpHandler({ listOf(token) }, d, BuildConfig.VERSION_NAME).handle("POST", "/mcp", mapOf("Authorization" to "Bearer ${token.secret}"), emptyMap(), body).body
        }
    }

    /** Called when an AI changed album covers, order or «Otros», so the screen shows it. */
    var onAlbumPrefs: (AlbumPrefs) -> Unit = {}

    /** A move an AI asked for (gallery_move, rename, merge, remove album): it waits for the person on the phone. */
    data class MoveRequest(val items: List<Media>, val album: String?, val from: String?)
    private val waiting = ArrayDeque<MoveRequest>()

    /** Told when a move is waiting; Luma's screen then asks Android's confirmation (now, or when it is opened). */
    var onMoveWaiting: () -> Unit = {}

    fun askMove(request: MoveRequest) { synchronized(waiting) { waiting.addLast(request) }; onMoveWaiting() }

    /** The next move waiting for the person, if any. */
    fun nextMove(): MoveRequest? = synchronized(waiting) { waiting.removeFirstOrNull() }

    /** Photos whose kept original an AI asked to restore: each waits for Android's confirmation on the phone. */
    private val restores = ArrayDeque<Media>()

    /** Told when a restore is waiting; Luma's screen then asks Android's confirmation. */
    var onRestoreWaiting: () -> Unit = {}

    fun askRestore(item: Media) { synchronized(restores) { restores.addLast(item) }; onRestoreWaiting() }

    /** The next restore waiting for the person, if any. */
    fun nextRestore(): Media? = synchronized(restores) { restores.removeFirstOrNull() }

    /** The real gallery: read fresh for each call (cached for 30 s), favorites shared with the screen. */
    private class AppData(private val context: Context) : GalleryData {
        private val source = MediaStoreSource(context)
        private val favorites = Favorites(context)
        private val albums = AlbumSettings(context)
        private val writer = MediaWriter(context)
        private val maker = Maker(context, writer)
        override fun askMove(items: List<Media>, album: String?, from: String?): Int {
            if (items.isEmpty()) return 0
            McpMode.askMove(MoveRequest(items, album, from)); return items.size
        }
        override suspend fun copy(items: List<Media>, album: String) = writer.copy(items, album).also { cache = null }
        override suspend fun readQr(item: Media) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { app.luma.gallery.edit.Render.load(context.contentResolver, item.uri, 2000) }.getOrNull()?.let { b ->
                app.luma.gallery.data.Qr.read(app.luma.gallery.edit.Render.pixels(b), b.width, b.height)
            }
        }
        override suspend fun cropProposals(item: Media, ratio: Float?) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            maker.thumbnail(item, 600)?.let { app.luma.gallery.edit.Render.suggestCrops(it, ratio) }.orEmpty()
        }
        override suspend fun cropIdeas(item: Media, ratio: Float?) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            maker.thumbnail(item, 600)?.let { app.luma.gallery.edit.Render.suggestCrops(it, ratio).map { i -> i.box to i.score } }.orEmpty()
        }
        override fun originals() = writer.originals.keys()
        override fun askRestore(item: Media): Boolean {
            if (!writer.originals.has(item.key)) return false
            McpMode.askRestore(item); return true
        }
        override suspend fun analyze(item: Media) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { app.luma.gallery.edit.Render.load(context.contentResolver, item.uri, 1600) }.getOrNull()?.let { b ->
                app.luma.gallery.edit.Looks.analyze(app.luma.gallery.edit.Render.pixels(b), b.width, b.height, app.luma.gallery.edit.Render.faces(b))
            }
        }
        override suspend fun trash() = if (android.os.Build.VERSION.SDK_INT >= 30) source.load(trashed = true) else emptyList()
        override fun albumPrefs() = albums.read()
        override fun setAlbumPrefs(prefs: AlbumPrefs) { albums.write(prefs); onAlbumPrefs(prefs) }
        override fun keptBursts() = albums.keptBursts
        override suspend fun exif(item: Media) = ExifReader.read(context.contentResolver, item.uri, MediaAccess.location(context))
        override fun places() = PlaceIndex(context).read()
        override suspend fun make(what: Making): String? = when (what) {
            is Making.Collage -> maker.collage(what.items, what.layout)?.let { "Collages" }
            is Making.Gif -> maker.gif(what.item, what.startMs, what.endMs)?.let { "Pictures/GIF" }
            is Making.Trim -> maker.trim(what.item, what.startMs, what.endMs)?.let { "Movies/Luma" }
            is Making.Scan -> maker.scan(what.items, what.mode, what.pdf).takeIf { it.isNotEmpty() }?.let { if (what.pdf) "Documents/Luma" else "Escaneos (${it.size})" }
            is Making.Edit -> maker.edit(what.item, what.ops)
            is Making.MotionVideo -> maker.motionVideo(what.item)?.let { "Movies/Luma" }
            is Making.Pdf -> writer.exportPdf(what.items, "Luma " + java.time.LocalDateTime.now().toString().take(16).replace(':', '-'))?.let { "Documents/Luma" }
            is Making.Still -> if (writer.still(what.item, replace = false)) what.item.folder else null
        }?.also { cache = null }
        private var cache: Pair<Long, List<Media>>? = null
        override suspend fun media(): List<Media> {
            cache?.takeIf { System.currentTimeMillis() - it.first < 30_000 }?.let { return it.second }
            return source.load().also { cache = System.currentTimeMillis() to it }
        }
        override fun favorites() = favorites.read()
        override fun setFavorite(key: String, on: Boolean) {
            val next = if (on) favorites.read() + key else favorites.read() - key
            favorites.write(next); onFavorites(next)
        }
    }
}
