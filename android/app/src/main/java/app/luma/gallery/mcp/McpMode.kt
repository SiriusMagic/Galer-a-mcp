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

    /** The real gallery: read fresh for each call (cached for 30 s), favorites shared with the screen. */
    private class AppData(private val context: Context) : GalleryData {
        private val source = MediaStoreSource(context)
        private val favorites = Favorites(context)
        private val albums = AlbumSettings(context)
        private val maker = Maker(context, MediaWriter(context))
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
