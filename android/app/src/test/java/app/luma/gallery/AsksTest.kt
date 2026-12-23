package app.luma.gallery

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Looper
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog as isDialogNode
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.ViewMatchers.isRoot
import app.luma.gallery.data.AlbumPrefs
import app.luma.gallery.data.AlbumSettings
import app.luma.gallery.data.AlbumSort
import app.luma.gallery.data.Media
import app.luma.gallery.data.Memories
import app.luma.gallery.mcp.Access
import app.luma.gallery.mcp.AskNotes
import app.luma.gallery.mcp.Change
import app.luma.gallery.mcp.Confirm
import app.luma.gallery.mcp.GalleryData
import app.luma.gallery.mcp.GalleryTools
import app.luma.gallery.mcp.LiveData
import app.luma.gallery.mcp.Making
import app.luma.gallery.mcp.McpHandler
import app.luma.gallery.mcp.McpMode
import app.luma.gallery.mcp.PendingAsks
import app.luma.gallery.mcp.Plan
import app.luma.gallery.mcp.ToolFailure
import app.luma.gallery.ui.GalleryActions
import app.luma.gallery.ui.GalleryState
import app.luma.gallery.ui.LumaApp
import app.luma.gallery.ui.Page
import app.luma.gallery.ui.theme.LumaTheme
import com.github.takahirom.roborazzi.captureRoboImage
import com.zirakusa.familia.hub.HubAsk
import com.zirakusa.familia.hub.HubIpc
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** What an AI asks: only the person's tap inside Luma does it, exactly as shown; and what other apps can't do by opening it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "es-w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AsksTest {
    @get:Rule val tmp = TemporaryFolder()
    @get:Rule val compose = createComposeRule()
    private val app: Application = RuntimeEnvironment.getApplication()
    private val manager = app.getSystemService(NotificationManager::class.java)
    private var time = 1_800_000_000_000
    private val day = 86_400_000L
    private fun m(id: Long, name: String, folder: String, taken: Long) = Media(id, Uri.parse("content://media/$id"), name, folder, taken / 1000, false, size = 100, takenAt = taken)
    private val now = System.currentTimeMillis()
    private var media = listOf(m(1, "playa\u202E.jpg", "Viajes", now - 30 * day), m(2, "monte.jpg", "Viajes", now - 31 * day), m(3, "f.jpg", "Familia", now - 40 * day),
        m(4, "a.jpg", "Camera", now - 365 * day), m(5, "b.jpg", "Camera", now - 366 * day + 3_600_000))
    private var savedPrefs = AlbumPrefs()
    private var savedFavorites = emptySet<String>()
    private val asks by lazy { PendingAsks(File(tmp.root, "asks.json")) { time } }
    private val moved = ArrayList<Plan>()
    private val data = object : GalleryData {
        override suspend fun media() = this@AsksTest.media
        override fun favorites() = savedFavorites
        override fun albumPrefs() = savedPrefs
        override fun originals() = setOf("i2")
    }
    private val state by lazy {
        GalleryState(savedFavorites, { savedFavorites = it }, savedPrefs, { savedPrefs = it }).also { s ->
            s.show(media); s.asks.pending = asks; s.asks.data = data; s.asks.launch = { runBlocking { it() } }
            s.asks.act = { p -> when (val c = p.change) {
                is Change.Favorite -> { s.setFavorite(p.items.single(), c.on); R.string.ask_done }
                is Change.Albums -> { s.updateAlbums { c.after }; R.string.ask_done }
                else -> { moved += p; null }
            } }
        }
    }

    private fun args(vararg a: Pair<String, Any>) = JSONObject().apply { a.forEach { (k, v) -> put(k, v) } }
    private fun ids(vararg k: String) = JSONArray(k.toList())
    private fun confirm(tool: String, args: JSONObject) = Confirm(Confirm.id(), tool, args, time)
    private fun ask(tool: String, vararg a: Pair<String, Any>) = confirm(tool, args(*a)).also { assertTrue(asks.add(it)) }
    private fun show() = compose.setContent { LumaTheme { LumaApp(state, true, {}, GalleryActions()) } }
    private fun review(c: Confirm) = runBlocking { state.asks.review(c.id) }
    private fun decide(yes: Boolean) = runBlocking { state.asks.decide(yes) }
    private fun open(c: Confirm) { review(c); compose.waitForIdle() }
    private fun sees(vararg texts: String) = texts.forEach { compose.onNode(hasText(it, substring = true) and hasAnyAncestor(isDialogNode())).assertExists() }
    private fun tap(text: String) { compose.onNodeWithText(text).performClick(); compose.waitForIdle(); time += PendingAsks.WINDOW_MS }
    private fun shot(name: String) { compose.waitForIdle(); onView(isRoot()).inRoot(isDialog()).captureRoboImage("build/screenshots/ask-$name.png") }

    // ── In the app ──

    @Test fun thePersonSeesItWholeAndOnlyTheTapActs() {
        show()
        val fav = ask("gallery_favorite", "id" to "i1", "favorite" to true); open(fav)
        sees("Arka quiere cambiar tus favoritas", "Se marcará como favorita", "playa\uFFFD.jpg", "Viajes"); assertTrue(savedFavorites.isEmpty())
        state.asks.close(); assertNotNull(asks.get(fav.id)); open(fav); tap("No"); assertNull(asks.get(fav.id)); assertTrue(savedFavorites.isEmpty())
        val again = ask("gallery_favorite", "id" to "i1", "favorite" to true); open(again); tap("Confirmar"); assertEquals(setOf("i1"), savedFavorites)
        review(again); assertNull(state.asks.shown)                                                                     // once
        open(ask("gallery_album_cover", "album" to "Viajes", "photo" to "i2")); sees("Álbum: Viajes", "Ahora", "playa", "Quedará así", "monte.jpg"); shot("portada"); tap("Confirmar")
        assertEquals("i2", savedPrefs.covers["Viajes"])
        open(ask("gallery_album_set_visible", "album" to "Familia", "visible" to false)); sees("Pasa a «Otros álbumes»"); tap("Confirmar"); assertEquals(setOf("Familia"), savedPrefs.others)
        open(ask("gallery_album_reorder", "sort" to "custom", "order" to ids("Familia", "Viajes"))); sees("Más fotos primero", "Personalizado", "1. Familia", "2. Viajes"); shot("orden"); tap("Confirmar")
        assertEquals(AlbumSort.CUSTOM to listOf("Familia", "Viajes"), savedPrefs.sort to savedPrefs.order)
        val memory = Memories.build(media).first()
        open(ask("gallery_memory_remove", "memory" to memory.id, "ids" to ids(memory.items[0].key))); sees("Salen de esta memoria", memory.items[0].name); tap("Confirmar")
        assertEquals(1, savedPrefs.memoryOut.size)
    }

    @Test fun movingCopyingAndRestoringShowEveryPhoto() {
        show()
        open(ask("gallery_move", "ids" to ids("i1", "i2", "i3"), "album" to "Familia")); sees("Pasan al álbum «Familia»", "Fotos y videos: 2", "monte.jpg", "Android te lo preguntará otra vez"); shot("mover")
        assertTrue(moved.isEmpty()); tap("Confirmar"); assertEquals(listOf("i1", "i2"), moved.single().items.map { it.key }); assertEquals(Change.Move("Familia"), moved.single().change)
        open(ask("gallery_copy", "ids" to ids("i3"), "album" to "Copias")); sees("Se copian al álbum «Copias»", "f.jpg"); tap("Confirmar"); assertEquals(Change.Copy("Copias"), moved.last().change)
        open(ask("gallery_album_rename", "album" to "Viajes", "name" to "Playas")); sees("Álbum: «Viajes»", "«Playas»", "monte.jpg"); tap("Confirmar"); assertEquals(Change.Move("Playas", "Viajes"), moved.last().change)
        open(ask("gallery_album_delete", "album" to "Viajes")); sees("El álbum desaparece", "monte.jpg"); tap("No"); assertEquals(3, moved.size)
        open(ask("gallery_edit_restore", "id" to "i2")); sees("La edición de ahora se pierde", "monte.jpg"); shot("restaurar"); tap("Confirmar"); assertEquals(Change.Restore, moved.last().change)
    }

    /** Whatever changes after it was seen (the photos, the albums, the question, the time): nothing is done. */
    @Test fun nothingRunsIfItIsNotWhatWasShown() {
        val before = media
        fun attempt(change: () -> Unit) {
            review(ask("gallery_album_rename", "album" to "Viajes", "name" to "Playas")); assertNotNull(state.asks.shown)
            change(); assertFalse(decide(true))
            assertTrue(state.asks.notice in listOf(R.string.ask_changed, R.string.ask_gone)); assertTrue(moved.isEmpty())
            media = before; time += PendingAsks.WINDOW_MS; state.asks.notice = null
        }
        attempt { media = media + m(9, "nueva.jpg", "Viajes", now) }                                                     // one more would have moved
        attempt { media = media.map { if (it.id == 2L) it.copy(size = 5) else it } }                                    // edited meanwhile
        attempt { media = media.filterNot { it.folder == "Viajes" } }
        attempt { File(tmp.root, "asks.json").let { f -> f.writeText(f.readText().replace("Playas", "Basura")) } }
        attempt { time += PendingAsks.TTL_MS + 1 }
        review(ask("gallery_album_set_visible", "album" to "Familia", "visible" to false)); state.updateAlbums { it.copy(covers = mapOf("Viajes" to "i1")) }
        assertFalse(decide(true)); assertTrue(savedPrefs.others.isEmpty()); assertEquals("i1", savedPrefs.covers["Viajes"])   // the person's own change stays
        val first = ask("gallery_favorite", "id" to "i1", "favorite" to true); review(first)
        review(ask("gallery_album_delete", "album" to "Viajes")); runBlocking { state.asks.review("nadie") }
        assertEquals(first.id, state.asks.shown!!.confirm.id)
    }

    /** While a photo is edited (or a collage made…) the question waits, and opens after. */
    @Test fun whatIsBeingMadeComesFirst() {
        listOf<(Boolean) -> Unit>({ state.editing = media[0].takeIf { _ -> it } }, { state.collage = media.takeIf { _ -> it } }, { state.scanning = media.takeIf { _ -> it } },
            { state.trimming = media[0].takeIf { _ -> it } }, { state.pdfPages = media.takeIf { _ -> it } }).forEach { work ->
            work(true); val c = ask("gallery_favorite", "id" to "i1", "favorite" to true); review(c)
            assertNull(state.asks.shown); assertEquals(R.string.ask_editing, state.asks.notice)
            runBlocking { state.asks.resume() }; assertNull(state.asks.shown)
            work(false); runBlocking { state.asks.resume() }; assertEquals(c.id, state.asks.shown!!.confirm.id)
            decide(false); time += PendingAsks.WINDOW_MS
        }
    }

    // ── The tools ──

    /** Only new files skip the question; nothing that exists changes, and not forever. */
    @Test fun onlyNewFilesSkipTheQuestionAndNotForever() {
        assertEquals(setOf("gallery_edit_apply", "gallery_collage", "gallery_export_gif", "gallery_video_trim", "gallery_scan_document", "gallery_motion_video", "gallery_export_pdf", "gallery_motion_off"),
            GalleryTools.all.filter { it.write }.map { it.name }.toSet() - GalleryTools.ASKING)
        assertTrue(GalleryTools.all.filter { it.name in GalleryTools.ASKING }.all { it.write && "only ASKS" in it.description })
        assertTrue(GalleryTools.ASKING.all { n -> GalleryTools.all.any { it.name == n } })
        val live = LiveData(app); var files = 0
        val limited = object : GalleryData by data { override fun mayCreate() = live.mayCreate(); override suspend fun make(what: Making): String { files++; return "Luma" } }
        fun edit() = runBlocking { GalleryTools.call("gallery_edit_apply", args("id" to "i1", "ops" to JSONArray().put(args("op" to "enhance"))), Access.WRITE, limited) }
        assertTrue(edit().getBoolean("by_arka"))
        assertEquals("TOO_MANY", assertThrows(ToolFailure::class.java) { repeat(LiveData.CREATE_MAX) { edit() } }.code); assertEquals(LiveData.CREATE_MAX, files)
        fun call(name: String, vararg a: Pair<String, Any>, d: GalleryData = data) = runBlocking { GalleryTools.call(name, args(*a), Access.WRITE, d) }
        assertEquals("CANNOT_ASK", assertThrows(ToolFailure::class.java) { call("gallery_album_delete", "album" to "Viajes") }.code)
        assertFalse(call("gallery_favorite", "id" to "i1", "favorite" to false).getBoolean("asked"))                      // it already isn't: nothing to ask
        val ten = object : GalleryData by data { override val canWrite = false }
        assertEquals("UNSUPPORTED", assertThrows(ToolFailure::class.java) { call("gallery_album_delete", "album" to "Viajes", d = ten) }.code)
        assertEquals("INVALID_ARGUMENT", assertThrows(ToolFailure::class.java) { call("gallery_memory_remove", "memory" to "x", "ids" to JSONArray((0..Plan.MAX_IDS).map { "i$it" })) }.code)
    }

    /** Before 1.1.1 each call had its own counter, so the limit never acted. */
    @Test fun theLimitPerMinuteActsOverIpc() {
        McpMode.load(app)
        repeat(McpHandler.PER_MINUTE) { McpMode.local("""{"jsonrpc":"2.0","id":1,"method":"ping"}""") }
        assertTrue(McpMode.local("""{"jsonrpc":"2.0","id":1,"method":"ping"}""")!!.contains("too many requests"))
    }

    @Test fun fewAtATimeOneAnswerAndAnEnd() {
        val old = ask("gallery_album_delete", "album" to "Viajes"); time += PendingAsks.TTL_MS + 1
        assertNull(asks.get(old.id)); assertNull(asks.take(old.id))
        val made = java.util.Collections.synchronizedList(mutableListOf<Confirm>())
        (1..8).map { Thread { repeat(15) { confirm("gallery_album_delete", args("album" to "Viajes")).let { c -> if (PendingAsks(File(tmp.root, "asks.json")) { time }.add(c)) made += c } } } }
            .onEach { it.start() }.forEach { it.join() }
        assertEquals(PendingAsks.PENDING, made.size)
        made.forEach { assertEquals(it.id, asks.take(it.id)?.id); assertNull(asks.take(it.id)) }
        repeat(PendingAsks.RECENT - PendingAsks.PENDING) { asks.take(ask("gallery_album_delete", "album" to "Viajes").id) }
        assertFalse(asks.add(confirm("gallery_album_delete", args("album" to "Viajes"))))                             // answering doesn't let it insist
        time += PendingAsks.WINDOW_MS; ask("gallery_album_delete", "album" to "Viajes")
    }

    @Test fun theNotificationOnlyOpensLuma() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS); time = System.currentTimeMillis()
        listOf(confirm("gallery_move", args("ids" to ids("i1"), "album" to "secreto")), confirm("gallery_album_rename", args("album" to "Viajes", "name" to "secreto")),
            confirm("gallery_favorite", args("id" to "i1", "favorite" to true))).forEach { assertTrue(AskNotes.post(app, it)) }
        val all = shadowOf(manager).allNotifications; assertEquals(3, all.size)
        all.forEach { n ->
            assertTrue(n.actions.isNullOrEmpty()); assertNull(n.fullScreenIntent)
            val pending = shadowOf(n.contentIntent)
            assertTrue(pending.isActivityIntent && pending.isImmutable); assertEquals(MainActivity::class.java.name, pending.savedIntent.component!!.className)
            assertEquals(setOf(MainActivity.EXTRA_ASK), pending.savedIntent.extras!!.keySet()); assertNull(pending.savedIntent.data)
            val words = n.extras.keySet().joinToString { @Suppress("DEPRECATION") n.extras.get(it).toString() }
            assertFalse(words, listOf("secreto", "Viajes", "playa").any { it in words })
        }
        assertEquals("TOO_MANY", assertThrows(ToolFailure::class.java) { AskNotes.post(app, confirm("gallery_album_delete", args("album" to "Viajes"))) }.code)
    }

    @Test fun withoutNotificationsItCannotAsk() {
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS); time = System.currentTimeMillis()
        val c = confirm("gallery_album_delete", args("album" to "Viajes")); assertFalse(AskNotes.post(app, c))
        assertEquals(0, shadowOf(manager).size()); assertNull(AskNotes.pending(app).take(c.id))                         // nothing saved to run later
    }

    // ── Other apps ──

    private fun luma(intent: Intent, look: (GalleryState, MainActivity) -> Unit) = Robolectric.buildActivity(MainActivity::class.java, intent).use { c ->
        c.setup(); shadowOf(Looper.getMainLooper()).idle()
        look(MainActivity::class.java.getDeclaredField("state").apply { isAccessible = true }.get(c.get()) as GalleryState, c.get())
    }
    private fun main(action: String? = null) = Intent(app, MainActivity::class.java).setAction(action)
    private fun send(a: MainActivity, i: Intent) { MainActivity::class.java.getDeclaredMethod("onNewIntent", Intent::class.java).apply { isAccessible = true }.invoke(a, i); shadowOf(Looper.getMainLooper()).idle() }

    /** Every way in with everything a hostile app can put: nothing moved, shared, deleted, answered or connected; the vault stays closed; and no crash. */
    @Test fun noIntentFromOutsideActs() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS, Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
        val c = Confirm(Confirm.id(), "gallery_album_reorder", args("sort" to "name"), System.currentTimeMillis()); AskNotes.pending(app).add(c)
        val photo = Uri.parse("content://media/external/images/media/1")
        listOf(main(), main(Intent.ACTION_VIEW).setDataAndType(photo, "image/jpeg"), main(Intent.ACTION_EDIT).setDataAndType(photo, "image/jpeg"), main(Intent.ACTION_DELETE).setData(photo),
            main(Intent.ACTION_SEND).setType("image/*").putExtra(Intent.EXTRA_STREAM, photo), main("com.zirakusa.gatewayhub.action.APP").putExtra("enable", true).putExtra("page", "VAULT"),
            main().putExtra(MainActivity.EXTRA_ASK, c.id), main().putExtra(MainActivity.EXTRA_ASK, "nadie"), main().putExtra(MainActivity.EXTRA_ASK, 7), main().putExtra(HubAsk.OPEN, true)).forEach { hostile ->
            luma(hostile) { state, a ->
                send(a, hostile); assertFalse(state.vaultOpen); assertTrue(state.page == Page.PHOTOS || state.page == Page.SETTINGS); assertNull(state.editing)
            }
            assertTrue("$hostile", generateSequence { shadowOf(app).nextStartedActivity }.none { true })
            assertEquals(AlbumPrefs(), AlbumSettings(app).read())
        }
        assertNotNull(AskNotes.pending(app).get(c.id)); assertFalse(HubIpc.enabled)
    }

    /** The whole way in the real activity: the notification opens it, nothing changes by itself, the tap does it. */
    @Test fun theNotificationsQuestionIsAnsweredInTheApp() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val c = Confirm(Confirm.id(), "gallery_album_reorder", args("sort" to "name"), System.currentTimeMillis()); assertTrue(AskNotes.post(app, c))
        luma(shadowOf(shadowOf(manager).allNotifications.single().contentIntent).savedIntent) { state, _ ->
            val end = System.currentTimeMillis() + 10_000
            while (state.asks.shown == null && System.currentTimeMillis() < end) { Thread.sleep(20); shadowOf(Looper.getMainLooper()).idle() }
            assertEquals(c.id, state.asks.shown!!.confirm.id); assertEquals(AlbumSort.COUNT, AlbumSettings(app).read().sort)
            state.asks.launch { state.asks.decide(true) }
            while (AlbumSettings(app).read().sort != AlbumSort.NAME && System.currentTimeMillis() < end) { Thread.sleep(20); shadowOf(Looper.getMainLooper()).idle() }
            assertEquals(AlbumSort.NAME, AlbumSettings(app).read().sort); assertEquals(0, shadowOf(manager).size())
        }
    }

    /** What the person is editing isn't closed by what another app sends. */
    @Test fun theEditSurvivesOtherApps() = luma(main()) { state, a ->
        state.editing = media[0]
        listOf(main(Intent.ACTION_VIEW), main().putExtra(HubAsk.OPEN, true), main().putExtra(MainActivity.EXTRA_ASK, "nadie")).forEach { send(a, it); assertEquals(media[0], state.editing) }
    }

    @Test fun onlyTheseDoorsAreOpen() {
        val flags = PackageManager.GET_ACTIVITIES or PackageManager.GET_RECEIVERS or PackageManager.GET_PROVIDERS or PackageManager.GET_SERVICES or PackageManager.MATCH_DISABLED_COMPONENTS
        val info = app.packageManager.getPackageInfo(app.packageName, flags)
        fun mine(name: String) = name.startsWith("app.luma") || name.startsWith("com.zirakusa")
        assertEquals(setOf(MainActivity::class.java.name), info.activities!!.filter { it.exported && mine(it.name) }.map { it.targetActivity ?: it.name }.toSet())
        assertTrue(info.receivers.orEmpty().none { it.exported && mine(it.name) }); assertTrue(info.services.orEmpty().none { it.exported && mine(it.name) })
        assertEquals(android.content.pm.ActivityInfo.LAUNCH_SINGLE_TOP, info.activities!!.first { it.name == MainActivity::class.java.name }.launchMode)   // an edit isn't left under a second Luma
        val open = info.providers!!.filter { it.exported }
        assertEquals(listOf("app.luma.gallery.mcp.HubLinkProvider"), open.map { it.name })
        open.forEach { assertNotNull(it.readPermission); assertNotNull(it.writePermission) }
    }

    @Test fun arkasConnectOpensThePageAndSwitchesNothing() {
        HubIpc.load(app); state.openHub = true; state.go(Page.SETTINGS); show(); compose.waitForIdle()
        compose.onNodeWithText("Solo tú puedes encenderlo", substring = true).assertExists(); assertFalse(state.openHub); assertFalse(HubIpc.enabled)
    }

    /** Coming from 1.1.0 with the switch on: off, and said once. */
    @Test fun theUpdateTurnsItOffAndSaysItOnce() {
        app.getSharedPreferences("hub_ipc", 0).edit().clear().putBoolean("enabled", true).commit()
        HubIpc.javaClass.getDeclaredField("prefs").apply { isAccessible = true }.set(HubIpc, null)
        HubIpc.load(app); assertFalse(HubIpc.enabled)
        show(); compose.waitForIdle()
        compose.onNodeWithText("ya no está conectada con Arka", substring = true).assertExists()
        compose.onNodeWithText("Entendido").performClick(); compose.waitForIdle(); assertNull(HubIpc.notice)
    }
}
