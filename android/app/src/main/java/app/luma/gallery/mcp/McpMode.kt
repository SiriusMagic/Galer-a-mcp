package app.luma.gallery.mcp

import android.content.Context
import androidx.core.content.edit
import app.luma.gallery.BuildConfig
import app.luma.gallery.MediaAccess
import app.luma.gallery.data.AlbumSettings
import app.luma.gallery.data.ExifReader
import app.luma.gallery.data.Favorites
import app.luma.gallery.data.Maker
import app.luma.gallery.data.Media
import app.luma.gallery.data.MediaStoreSource
import app.luma.gallery.data.MediaWriter
import app.luma.gallery.data.PlaceIndex
import app.luma.gallery.data.Twin
import app.luma.gallery.data.TwinIndex
import app.luma.gallery.data.Twins

/**
 * This app's tools for Arka (Gateway Hub), answered on the phone over Android IPC only (FAMILIA.md §3): no server, port,
 * relay or stored token. [HubLinkProvider] (module `familia` › hub) checks it is Arka, the switch and the signature.
 */
object McpMode {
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
        data = LiveData(app)
    }

    private var data: GalleryData? = null
    /** One for all the calls: it counts them ([McpHandler.PER_MINUTE]). */
    private val handler by lazy { McpHandler({ listOf(token) }, data!!, BuildConfig.VERSION_NAME) }

    /** One JSON-RPC request from Arka (through [HubLinkProvider]). Null before [load]. */
    fun local(body: String): String? {
        if (data == null) return null
        return kotlinx.coroutines.runBlocking {
            handler.handle("POST", "/mcp", mapOf("Authorization" to "Bearer ${token.secret}"), emptyMap(), body).body
        }
    }
}

/**
 * The real gallery, read for each call (cached for 30 s; [fresh]: never, for the question the person is answering). It
 * reads, makes new files and asks ([AskNotes]); it can't change anything that exists.
 */
class LiveData(private val context: Context, private val fresh: Boolean = false) : GalleryData {
    private val source = MediaStoreSource(context)
    private val favorites = Favorites(context)
    private val albums = AlbumSettings(context)
    private val writer = MediaWriter(context, mark = " · Arka")
    private val maker = Maker(context, writer)
    override fun ask(confirm: Confirm) = AskNotes.post(context, confirm)
    override val canWrite get() = android.os.Build.VERSION.SDK_INT >= 30

    private val made = ArrayDeque<Long>()
    /** At most [CREATE_MAX] new files every ten minutes. */
    override fun mayCreate(): Boolean = synchronized(made) {
        val at = android.os.SystemClock.elapsedRealtime()
        while (made.isNotEmpty() && at - made.first() >= PendingAsks.WINDOW_MS) made.removeFirst()
        if (made.size >= CREATE_MAX) false else made.add(at)
    }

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
    override suspend fun analyze(item: Media) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        runCatching { app.luma.gallery.edit.Render.load(context.contentResolver, item.uri, 1600) }.getOrNull()?.let { b ->
            app.luma.gallery.edit.Looks.analyze(app.luma.gallery.edit.Render.pixels(b), b.width, b.height, app.luma.gallery.edit.Render.faces(b))
        }
    }
    override suspend fun trash() = if (android.os.Build.VERSION.SDK_INT >= 30) source.load(trashed = true) else emptyList()
    override fun albumPrefs() = albums.read()
    override fun keptBursts() = albums.keptBursts
    override suspend fun exif(item: Media) = ExifReader.read(context.contentResolver, item.uri, MediaAccess.location(context))
    override fun places() = PlaceIndex(context).read()
    private var twins: Triple<List<Media>, Long, Pair<Int, List<Twin>>>? = null
    /** Kept for 30 s, like the list, so asking again and again costs nothing. */
    override suspend fun twins(media: List<Media>): Pair<Int, List<Twin>> {
        twins?.takeIf { it.first === media && System.currentTimeMillis() - it.second < 30_000 }?.let { return it.third }
        return kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            val marks = TwinIndex(context).read()
            media.count { m -> marks[m.key]?.takeIf { it.of(m) }?.print != null } to Twins.find(media, marks, favorites(), albums.keptTwins)
        }.also { twins = Triple(media, System.currentTimeMillis(), it) }
    }
    override suspend fun seen(query: String, media: List<Media>): Triple<Boolean, Int, List<Pair<Media, Float>>?> {
        if (!app.luma.gallery.data.SightLink.installed(context)) return Triple(false, 0, null)
        val desk = app.luma.gallery.data.SightDesk.of(context)
        val read = desk.ready(media)
        return Triple(true, read, if (read == 0) null else desk.search(query, media, favorites()))
    }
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
        cache?.takeIf { !fresh && System.currentTimeMillis() - it.first < 30_000 }?.let { return it.second }
        return source.load().also { cache = System.currentTimeMillis() to it }
    }
    override fun favorites() = favorites.read()

    companion object { const val CREATE_MAX = 20 }
}
