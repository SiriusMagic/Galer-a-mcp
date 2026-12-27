package app.luma.gallery

import androidx.compose.runtime.*
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.core.net.toUri
import android.provider.MediaStore
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.luma.gallery.data.AlbumRules
import app.luma.gallery.data.AlbumSettings
import app.luma.gallery.data.Appearance
import app.luma.gallery.data.ExifReader
import app.luma.gallery.data.Maker
import app.luma.gallery.data.PlaceIndex
import app.luma.gallery.data.SightDesk
import app.luma.gallery.data.SightScan
import app.luma.gallery.data.TwinIndex
import app.luma.gallery.data.TwinScan
import app.luma.gallery.data.Twins
import app.luma.gallery.data.SaveMode
import app.luma.gallery.data.Favorites
import app.luma.gallery.ui.theme.ThemeMode
import app.luma.gallery.data.Media
import app.luma.gallery.data.MediaStoreSource
import app.luma.gallery.data.MediaWriter
import app.luma.gallery.data.Opener
import app.luma.gallery.data.Openers
import app.luma.gallery.ui.screens.OpenWithDialog
import app.luma.gallery.data.Vault
import app.luma.gallery.mcp.AskNotes
import app.luma.gallery.mcp.Change
import app.luma.gallery.mcp.LiveData
import app.luma.gallery.mcp.McpMode
import app.luma.gallery.ui.Page
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.zirakusa.familia.hub.HubAsk
import com.zirakusa.familia.hub.HubIpc
import app.luma.gallery.ui.GalleryActions
import app.luma.gallery.ui.GalleryState
import app.luma.gallery.ui.LumaApp
import app.luma.gallery.ui.VaultDesk
import app.luma.gallery.ui.theme.LumaTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.zirakusa.familia.Languages
import app.luma.gallery.ui.screens.AppLook

/** FragmentActivity: the vault asks for the phone's lock with BiometricPrompt. */
class MainActivity : FragmentActivity() {
    /** Ajustes › Idioma (family module, as in Stone). */
    override fun attachBaseContext(newBase: android.content.Context) = super.attachBaseContext(Languages.wrap(newBase))

    private lateinit var state: GalleryState
    private val notifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppIcon.load(this)
        enableEdgeToEdge()
        val favorites = Favorites(this)
        val source = MediaStoreSource(this)
        val writer = MediaWriter(this)
        val vault = Vault(this, writer)
        val albumSettings = AlbumSettings(this)
        albumSettings.migrateSaveMode(updated = runCatching {
            packageManager.getPackageInfo(packageName, 0).let { it.firstInstallTime < it.lastUpdateTime }
        }.getOrDefault(false))
        val maker = Maker(this, writer)
        val placeIndex = PlaceIndex(this)
        val twinScan = TwinScan.of(contentResolver, TwinIndex(this))
        val sight = SightDesk.of(this)
        HubIpc.load(this)
        McpMode.load(this)
        state = GalleryState(favorites.read(), favorites::write, albumSettings.read(), albumSettings::write,
            albumSettings.keptBursts, { albumSettings.keptBursts = it }, albumSettings.keptTwins, { albumSettings.keptTwins = it }).apply { places = placeIndex.read() }
        state.asks.run {
            pending = AskNotes.pending(this@MainActivity); data = LiveData(this@MainActivity, fresh = true)
            original = { writer.originals.kept(it.key) }
            launch = { work -> lifecycleScope.launch { work() } }
            onDecided = { id -> AskNotes.cancel(this@MainActivity, id) }
        }
        open(intent)
        val appearance = Appearance(this)
        setContent {
            var mode by remember { mutableStateOf(appearance.mode) }
            var accent by remember { mutableStateOf(appearance.accent) }
            val dark = mode == ThemeMode.DARK || (mode == ThemeMode.SYSTEM && androidx.compose.foundation.isSystemInDarkTheme())
            LumaTheme(dark, accent) {
                // Arka's questions come as notifications: asked for once, when the person turns the connection on.
                LaunchedEffect(HubIpc.enabled) {
                    val prefs = getSharedPreferences("mcp", MODE_PRIVATE)
                    if (HubIpc.enabled && Build.VERSION.SDK_INT >= 33 && !AskNotes.allowed(this@MainActivity) && !prefs.getBoolean(ASKED_NOTIFICATIONS, false)) {
                        prefs.edit { putBoolean(ASKED_NOTIFICATIONS, true) }; notifications.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
                var location by remember { mutableStateOf(MediaAccess.location(this)) }
                val askLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { location = it }
                val scope = rememberCoroutineScope()
                var granted by remember { mutableStateOf(MediaAccess.granted(this)) }
                fun reload() = scope.launch {
                    if (!granted) return@launch
                    state.show(source.load(), if (Build.VERSION.SDK_INT >= 30) source.load(trashed = true) else emptyList())
                    state.showHidden(vault.list())
                }
                // «Buscar por lo que se ve»: with Luma in front, the add-on goes on with the photos it has not read (once the person asked).
                var sightAgain by remember { mutableIntStateOf(0) }
                LaunchedEffect(state.media, sightAgain) {
                    repeatOnLifecycle(Lifecycle.State.STARTED) {
                        val media = state.media
                        state.sight = sight.state(media)
                        var end = SightScan.End.BUSY // the work done while charging may be at it
                        while (true) {
                            end = sight.read(media) { left, hot -> withContext(Dispatchers.Main) { state.sight = state.sight.copy(left = left, running = true, hot = hot) } }
                            state.sight = sight.state(media).copy(silent = end == SightScan.End.NO_ANSWER)
                            if (end != SightScan.End.BUSY) break
                            delay(10_000)
                        }
                    }
                }
                /** What to do once Android's confirmation comes back (moving needs write access; hiding deletes originals). */
                /** «Abrir con…»: the item and the apps that can open it (Stone first). */
                var opening by remember { mutableStateOf<Pair<Media, List<Opener>>?>(null) }
                var afterConfirm by remember { mutableStateOf<(suspend (Boolean) -> Unit)?>(null) }
                val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
                    granted = MediaAccess.granted(this); reload()
                }
                // Android asks the user before trashing, restoring or deleting; the lists are read again afterwards.
                val confirm = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
                    val ok = it.resultCode == RESULT_OK
                    val then = afterConfirm; afterConfirm = null
                    scope.launch { then?.invoke(ok); if (ok) state.viewing = null; reload() }
                }
                fun ask(request: android.app.PendingIntent, then: (suspend (Boolean) -> Unit)? = null) {
                    afterConfirm = then
                    confirm.launch(IntentSenderRequest.Builder(request.intentSender).build())
                }
                fun say(text: String) = android.widget.Toast.makeText(this, text, android.widget.Toast.LENGTH_LONG).show()
                val desk = remember {
                    VaultDesk(vault, state, scope, { then -> VaultLock.ask(this, then) { say(getString(R.string.vault_needs_lock)) } }) { text, n -> say(if (n == null) getString(text) else getString(text, n)) }
                        .also { lockOnStop = it::left }
                }
                // Out of the vault by any way: its key leaves the memory. Inside, no screenshots, and nothing in the recent apps.
                LaunchedEffect(state.vaultOpen) { if (!state.vaultOpen) vault.lock() }
                LaunchedEffect(state.page) {
                    if (state.page == Page.VAULT) window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE) else window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
                }
                /**
                 * A move of whole albums (Renombrar, Fusionar, «Quitar solo el álbum») or one an AI asked for and the person
                 * confirmed: Android asks, then the files move and the settings of the album [from] follow.
                 */
                fun moveAsked(items: List<Media>, album: String?, from: String?) {
                    if (items.isEmpty() || Build.VERSION.SDK_INT < 30) { from?.let { f -> state.updateAlbums { AlbumRules.renamed(it, f, album) } }; return }
                    ask(MediaStore.createWriteRequest(contentResolver, items.map { it.uri })) { ok ->
                        if (ok) {
                            val n = writer.move(items, album)
                            from?.let { f -> state.updateAlbums { AlbumRules.renamed(it, f, album) } }
                            say(if (album == null) resources.getQuantityString(R.plurals.album_removed, n, n) else resources.getQuantityString(R.plurals.moved, n, n, album))
                        }
                    }
                }
                /** «Restaurar original» (from the viewer, or asked by Arka): Android asks the person, then the kept original goes back. */
                fun restoreAsked(item: Media) {
                    if (Build.VERSION.SDK_INT < 30 || !writer.originals.has(item.key)) return
                    ask(MediaStore.createWriteRequest(contentResolver, listOf(item.uri))) { ok ->
                        if (ok) say(getString(if (writer.restoreOriginal(item)) R.string.restore_original_done else R.string.edit_save_failed))
                    }
                }
                // What an AI asked and the person confirmed in AskDialog. Moving and restoring go on to Android's own question.
                SideEffect {
                    state.asks.act = { p ->
                        when (val c = p.change) {
                            is Change.Favorite -> { state.setFavorite(p.items.single(), c.on); R.string.ask_done }
                            is Change.Albums -> { state.updateAlbums { c.after }; R.string.ask_done }
                            is Change.Copy -> writer.copy(p.items, c.album).let { n -> reload(); say(resources.getQuantityString(R.plurals.copied_to, n, n, c.album)); null }
                            is Change.Move -> { moveAsked(p.items, c.album, c.from); null }
                            Change.Restore -> { restoreAsked(p.items.single()); null }
                        }
                    }
                }
                /** A new file made (or not): says so and shows it. */
                fun done(ok: Boolean, saved: Int): Boolean { say(getString(if (ok) saved else R.string.make_failed)); if (ok) reload(); return ok }
                // Coming back to Luma (a photo taken, deleted elsewhere, access changed) shows the current state.
                LifecycleResumeEffect(Unit) { granted = MediaAccess.granted(this@MainActivity); reload(); onPauseOrDispose { } }
                val uris = { items: List<Media> -> items.map { it.uri } }
                opening?.let { (item, apps) ->
                    OpenWithDialog(apps, { app ->
                        opening = null
                        runCatching { startActivity(Openers.intent(item.uri, item.isVideo).setClassName(app.packageName, app.activity)) }
                    }) { opening = null }
                }
                LumaApp(state, granted, { ask.launch(MediaAccess.permissions()) }, GalleryActions(
                    share = ::share,
                    trash = if (Build.VERSION.SDK_INT >= 30) { items -> ask(MediaStore.createTrashRequest(contentResolver, uris(items), true)) } else null,
                    restore = { if (Build.VERSION.SDK_INT >= 30) ask(MediaStore.createTrashRequest(contentResolver, uris(it), false)) },
                    deleteForever = { if (Build.VERSION.SDK_INT >= 30) ask(MediaStore.createDeleteRequest(contentResolver, uris(it))) },
                    edit = { open(Intent.ACTION_EDIT, it) },
                    loadEdit = { item ->
                        // A failure shows in the editor itself, with «Volver» and «Reintentar» (LumaApp › Editor).
                        withContext(Dispatchers.IO) { runCatching { app.luma.gallery.edit.Render.load(contentResolver, item.uri) }.getOrNull() }
                    },
                    saveEdit = { item, picture, mode ->
                        // «Reemplazar original»: only JPEG, and only after Android's confirmation; anything else is a copy.
                        if (mode == SaveMode.REPLACE && writer.mime(item) == "image/jpeg" && Build.VERSION.SDK_INT >= 30) {
                            ask(MediaStore.createWriteRequest(contentResolver, uris(listOf(item)))) { ok ->
                                if (ok && writer.overwrite(item, picture)) say(getString(R.string.edit_replaced))
                                else if (ok) say(getString(R.string.edit_save_failed))
                            }
                            true
                        } else {
                            if (mode == SaveMode.REPLACE) say(getString(if (Build.VERSION.SDK_INT < 30) R.string.save_replace_needs_11 else R.string.save_replace_only_jpeg))
                            val folder = writer.saveEdited(item, picture)
                            if (mode != SaveMode.REPLACE) say(if (folder != null) getString(R.string.edit_saved, folder) else getString(R.string.edit_save_failed))
                            if (folder != null) reload()
                            folder != null
                        }
                    },
                    hasOriginal = { writer.originals.has(it.key) },
                    restoreOriginal = { restoreAsked(it) },
                    placeOf = { item -> withContext(Dispatchers.IO) { maker.placeOf(item) } },
                    saveMode = { albumSettings.saveMode },
                    setSaveMode = { albumSettings.saveMode = it },
                    exif = { item -> withContext(Dispatchers.IO) { ExifReader.read(contentResolver, item.uri, MediaAccess.location(this@MainActivity)) } },
                    hasLocation = { location },
                    askLocation = { askLocation.launch(MediaAccess.LOCATION) },
                    findPlaces = { progress ->
                        withContext(Dispatchers.IO) {
                            val found = placeIndex.read().toMutableMap()
                            val todo = state.media.filter { !it.isVideo && it.key !in found }
                            todo.forEachIndexed { i, m ->
                                val e = ExifReader.read(contentResolver, m.uri, true)
                                found[m.key] = if (e?.hasLocation == true) e.latitude!! to e.longitude!! else null
                                if (i % 20 == 0) { withContext(Dispatchers.Main) { progress(i, todo.size) }; placeIndex.write(found) }
                            }
                            placeIndex.write(found)
                            found
                        }
                    },
                    findTwins = { progress ->
                        val media = state.media; val favorites = state.favorites
                        val marks = twinScan.run(media) { d, t -> withContext(Dispatchers.Main) { progress(d, t) } }
                        withContext(Dispatchers.Default) { Twins.find(media, marks, favorites) }
                    },
                    searchSeen = { phrase -> sight.search(phrase, state.media, state.favorites)?.map { it.first } },
                    readSeen = { on -> sight.on = on; sightAgain++ },
                    hideSight = { sight.hidden = true; state.sight = state.sight.copy(hidden = true) },
                    openStore = packageManager.getLaunchIntentForPackage("com.zirakusa.tienda")?.let { store -> { runCatching { startActivity(store) }; Unit } },
                    preview = { item, side -> withContext(Dispatchers.IO) { maker.thumbnail(item, side) } },
                    collage = { items, layout, bg -> done(maker.collage(items, layout, bg) != null, R.string.collage_saved) },
                    scan = { items, corners, mode, pdf -> done(maker.scan(items, mode, pdf, corners).isNotEmpty(), R.string.scan_saved) },
                    trim = { item, s, e -> done(maker.trim(item, s, e) != null, R.string.video_saved) },
                    gif = { item, s, e -> done(maker.gif(item, s, e) != null, R.string.gif_saved) },
                    motionVideo = { item -> scope.launch { if (maker.motionVideo(item) != null) { say(getString(R.string.video_saved)); reload() } else say(getString(R.string.motion_none)) } },
                    wallpaper = { open(Intent.ACTION_ATTACH_DATA, it) },
                    openWith = { item -> opening = item to Openers.find(this, item) },
                    copyClipboard = {
                        getSystemService(android.content.ClipboardManager::class.java)
                            ?.setPrimaryClip(android.content.ClipData.newUri(contentResolver, it.name, it.uri))
                        android.widget.Toast.makeText(this, R.string.copied, android.widget.Toast.LENGTH_SHORT).show()
                    },
                    move = { items, album ->
                        if (Build.VERSION.SDK_INT >= 30) ask(MediaStore.createWriteRequest(contentResolver, uris(items))) { ok ->
                            if (ok) writer.move(items, album).let { n -> say(resources.getQuantityString(R.plurals.moved, n, n, album)) }
                        }
                    },
                    copy = { items, album ->
                        // Items already in that album are not copied again (no duplicates).
                        val todo = AlbumRules.toCopy(items, album, state.media)
                        scope.launch {
                            val n = if (todo.isEmpty()) 0 else writer.copy(todo, album)
                            say(resources.getQuantityString(R.plurals.copied_to, n, n, album) +
                                (items.size - todo.size).let { skip -> if (skip > 0) " " + resources.getQuantityString(R.plurals.already_there, skip, skip) else "" })
                            reload()
                        }
                    },
                    moveAlbum = { from, items, album -> moveAsked(items, album, from) },
                    hide = { items ->
                        fun put() = scope.launch {
                            val pairs = vault.hide(items.map { it to writer.mime(it) }, { contentResolver.loadThumbnail(it.uri, android.util.Size(Vault.SMALL, Vault.SMALL), null) }) { contentResolver.openFileDescriptor(it, "r") }
                            val added = pairs.map { it.second }; val done = pairs.map { it.first }
                            if (done.size < items.size) say(getString(R.string.vault_not_in, items.size - done.size))
                            if (Build.VERSION.SDK_INT >= 30 && done.isNotEmpty()) ask(MediaStore.createDeleteRequest(contentResolver, uris(done))) { ok ->
                                if (ok) {
                                    done.forEach { writer.originals.forget(it.key) } // a copy from before an edit would stay without encryption
                                    say(resources.getQuantityString(R.plurals.hidden_done, done.size, done.size))
                                } else vault.erase(added) // cancelled: nothing hidden
                            } else { vault.erase(added); reload() }
                        }
                        if (vault.ready) put() else desk.open { put() } // the first time: the rescue code goes before
                    },
                    pdf = { items ->
                        val pdf = writer.exportPdf(items, "Luma " + java.time.LocalDateTime.now().toString().take(16).replace(':', '-'))
                        if (pdf == null) say(getString(R.string.pdf_failed)) else {
                            say(getString(R.string.pdf_done))
                            runCatching { startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(pdf, "application/pdf").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) }
                        }
                        pdf != null
                    },
                    isMotion = { item -> !item.isVideo && withContext(Dispatchers.IO) {
                        item.size <= 60L * 1024 * 1024 && runCatching { contentResolver.openInputStream(item.uri)?.use { app.luma.gallery.data.MotionPhoto.videoStart(it.readBytes()) != null } }.getOrNull() == true
                    } },
                    motionOff = { item ->
                        // As Ajustes › Cómo guardar says: a still copy, or the original replaced after Android asks.
                        if (albumSettings.saveMode == SaveMode.REPLACE && Build.VERSION.SDK_INT >= 30) ask(MediaStore.createWriteRequest(contentResolver, uris(listOf(item)))) { ok ->
                            if (ok) say(getString(if (writer.still(item, replace = true)) R.string.motion_off_done else R.string.motion_none))
                        } else scope.launch { say(getString(if (writer.still(item, replace = false)) R.string.motion_off_done else R.string.motion_none)); reload() }
                    },
                    readQr = { item -> withContext(Dispatchers.IO) {
                        runCatching { app.luma.gallery.edit.Render.load(contentResolver, item.uri, 2000) }.getOrNull()?.let { b ->
                            app.luma.gallery.data.Qr.read(app.luma.gallery.edit.Render.pixels(b), b.width, b.height)
                        }
                    } },
                    openUri = { text -> runCatching { startActivity(Intent(Intent.ACTION_VIEW, text.trim().toUri())) } },
                    copyText = { text ->
                        getSystemService(android.content.ClipboardManager::class.java)?.setPrimaryClip(android.content.ClipData.newPlainText("QR", text))
                        android.widget.Toast.makeText(this, R.string.copied, android.widget.Toast.LENGTH_SHORT).show()
                    },
                    widgetOn = { albumSettings.widget },
                    setWidgetOn = { app.luma.gallery.widget.FeaturedWidget.setOn(this, it) },
                    openVault = { desk.open() }, codeWritten = desk::written, rescueVault = desk::rescue, showCode = desk::showCode, hiddenPicture = vault::picture,
                    unhide = { list -> scope.launch { vault.restore(list).let { n -> say(resources.getQuantityString(R.plurals.unhidden, n, n)) }; reload() } },
                    eraseHidden = { list -> scope.launch { vault.erase(list); reload() } },
                    openArka = ::openArka,
                )) {
                    AppLook(mode, accent, { mode = it; appearance.mode = it }, { accent = it; appearance.accent = it })
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); open(intent) }

    override fun onResume() { super.onResume(); HubIpc.refresh() }

    /**
     * A notification of Arka. Any app can start Luma with these extras, so they only open a page or a question that is
     * already waiting (its id is random): nothing is answered, changed or turned on without a tap here.
     */
    private fun open(intent: Intent?) = try {
        val ask = intent?.getStringExtra(EXTRA_ASK)
        if (ask != null) state.asks.launch { state.asks.review(ask) }
        else if (HubAsk.opens(intent)) { intent?.removeExtra(HubAsk.OPEN); state.openHub = true; state.go(Page.SETTINGS) }
        Unit
    } catch (_: RuntimeException) { }                                                             // extras another app broke on purpose

    companion object {
        /** What an AI asked, to see and decide ([app.luma.gallery.mcp.PendingAsks]). */
        const val EXTRA_ASK = "ask"
        private const val ASKED_NOTIFICATIONS = "asked_notifications"
    }

    /** «Modo MCP» in Ajustes: it is turned on, allowed on the phone and given tokens in Arka, so this opens Arka. */
    private fun openArka() {
        val open = packageManager.getLaunchIntentForPackage("com.zirakusa.gatewayhub")
        if (open != null) startActivity(open) else android.widget.Toast.makeText(this, R.string.mcp_no_arka, android.widget.Toast.LENGTH_LONG).show()
    }

    /** Leaving Luma closes the vault: the lock is asked again next time. */
    override fun onStop() { super.onStop(); lockOnStop?.invoke() }
    var lockOnStop: (() -> Unit)? = null

    private fun share(items: List<Media>) {
        Sharing.intent(items)?.let { startActivity(Intent.createChooser(it, getString(R.string.share))) }
    }

    /** Edit or play in another app; if the phone has none, nothing happens. */
    private fun open(action: String, item: Media) {
        val intent = Intent(action).setDataAndType(item.uri, if (item.isVideo) "video/*" else "image/*")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        runCatching { startActivity(Intent.createChooser(intent, null)) }
    }
}
