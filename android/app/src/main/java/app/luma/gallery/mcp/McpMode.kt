package app.luma.gallery.mcp

import android.content.Context
import androidx.core.content.edit
import app.luma.gallery.BuildConfig
import app.luma.gallery.data.Favorites
import app.luma.gallery.data.Media
import app.luma.gallery.data.MediaStoreSource
import app.luma.gallery.index.Facts
import app.luma.gallery.index.SqlFacts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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

    /** The real gallery: read fresh for each call (cached for 30 s), favorites shared with the screen. */
    private class AppData(context: Context) : GalleryData {
        private val source = MediaStoreSource(context)
        private val facts = SqlFacts(context)
        private val favorites = Favorites(context)
        private var cache: Pair<Long, List<Media>>? = null
        override suspend fun media(): List<Media> {
            cache?.takeIf { System.currentTimeMillis() - it.first < 30_000 }?.let { return it.second }
            return source.load().also { cache = System.currentTimeMillis() to it }
        }
        override suspend fun facts(): Map<String, Facts> = withContext(Dispatchers.IO) { facts.all().associateBy { it.key } }
        override fun favorites() = favorites.read()
        override fun setFavorite(key: String, on: Boolean) {
            val next = if (on) favorites.read() + key else favorites.read() - key
            favorites.write(next); onFavorites(next)
        }
    }
}
