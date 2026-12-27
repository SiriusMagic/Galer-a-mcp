package app.luma.gallery

import android.content.Context
import android.graphics.Bitmap
import android.os.ParcelFileDescriptor
import android.net.Uri
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import app.luma.gallery.data.KeyBox
import app.luma.gallery.data.Media
import app.luma.gallery.data.Opened
import app.luma.gallery.data.Vault
import app.luma.gallery.ui.GalleryState
import app.luma.gallery.ui.Page
import app.luma.gallery.ui.VaultDesk
import app.luma.gallery.ui.VaultStep
import app.luma.gallery.ui.screens.VaultCodeScreen
import app.luma.gallery.ui.screens.VaultScreen
import app.luma.gallery.ui.theme.LumaTheme
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Instead of the phone's security chip. */
class FakeKeyBox : KeyBox {
    var key: Byte? = null; var askAgain = false; var broken = false; private var made = 0
    override fun close(seed: ByteArray): ByteArray? = if (broken) null else { key = (++made).toByte(); byteArrayOf(key!!) + seed.map { (it.toInt() xor 0x5A).toByte() } }
    override fun open(closed: ByteArray): Opened = when {
        askAgain -> Opened.AskAgain
        key == null || closed[0] != key -> Opened.Lost
        else -> Opened.Seed(closed.drop(1).map { (it.toInt() xor 0x5A).toByte() }.toByteArray())
    }
}

/** [text] as an open file. */
fun descriptor(text: String): ParcelFileDescriptor {
    val file = File.createTempFile("luma", null).apply { writeText(text); deleteOnExit() }
    return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "es-w360dp-h800dp-xhdpi")
class VaultTest {
    @get:Rule val compose = createComposeRule()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val dir = File(context.filesDir, "vault")
    private val box = FakeKeyBox()
    private fun photo(id: Long, name: String) = Media(id, Uri.parse("content://media/$id"), name, "Camera", 1_767_225_600, false)
    private fun vault() = Vault(context, box = box) { 7 }
    private suspend fun started() = vault().apply { newCode(); assertTrue(start()) }
    private suspend fun Vault.put(vararg items: Media, open: (Uri) -> ParcelFileDescriptor? = { descriptor(SECRET) }) =
        hide(items.map { it to "image/jpeg" }, { Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888) }, open)

    @Test fun nothingInTheFolderCanBeReadAndHidingDoesNotNeedTheVaultOpen() = runBlocking {
        started().lock()
        val closed = vault()
        assertEquals(1, closed.put(photo(1, "cedula.jpg")).size)
        assertTrue(closed.list().isEmpty()); assertNull(closed.code()); assertFalse(closed.isOpen)
        val files = dir.listFiles()!!.toList()
        assertEquals(5, files.size) // publica, llave, .age, .mini, .ficha
        files.forEach { f -> val text = f.readBytes().toString(Charsets.ISO_8859_1); listOf(SECRET, "cedula", "Camera", "JFIF").forEach { assertFalse("${f.name}: $it", it in text) } }
        assertEquals(Vault.Door.OPEN, closed.unlock())
        val e = closed.list().single()
        assertEquals("cedula.jpg", e.name); assertEquals(7, e.hiddenAt); assertTrue(e.sealed)
        assertEquals(8, closed.picture(e)!!.width)
        closed.lock(); assertNull(closed.picture(e)); assertTrue(closed.list().isEmpty())
        closed.erase(listOf(e)); assertEquals(setOf("publica", "llave"), dir.list()!!.toSet())
    }

    @Test fun nothingIsHiddenBeforeTheCodeIsWrittenDown() = runBlocking {
        val v = vault()
        assertEquals(Vault.Door.NEW, v.unlock())
        val code = v.newCode()
        assertEquals(code, v.newCode()) // looking away does not change what is already on paper
        assertFalse(v.ready); assertTrue(v.put(photo(1, "a.jpg")).isEmpty()); assertTrue(dir.list()!!.isEmpty())
        assertTrue(v.start()); assertEquals(code, v.code()); assertFalse(v.start())
        box.broken = true; File(dir, "publica").delete(); File(dir, "llave").delete()
        assertNull(vault().newCode()); assertFalse(vault().ready)
    }

    @Test fun whenThePhoneLosesTheKeyOnlyTheCodeOpens() = runBlocking {
        val v = started(); val code = v.code()!!; v.put(photo(1, "a.jpg")); v.lock()
        box.askAgain = true; assertEquals(Vault.Door.ASK_AGAIN, v.unlock()); box.askAgain = false
        box.key = null
        assertEquals(Vault.Door.NEEDS_CODE, v.unlock()); assertFalse(v.isOpen)
        assertEquals(1, v.put(photo(2, "b.jpg")).size) // still seals
        val other = app.luma.gallery.data.Motor.codigo(ByteArray(16))!!.decodeToString()
        assertNull(v.rescue(other)); assertNull(v.rescue("")); assertNull(v.rescue(code.dropLast(1)))
        box.broken = true; assertEquals(false, v.rescue(code)); assertFalse(v.isOpen); box.broken = false
        assertEquals(true, v.rescue(" " + code.lowercase().replace('-', ' ')))
        assertEquals(setOf("a.jpg", "b.jpg"), v.list().map { it.name }.toSet())
        assertEquals(Vault.Door.OPEN, vault().unlock()) // the phone has a key again
        // Without «llave» or «publica» it is never taken for a new vault.
        File(dir, "llave").delete(); File(dir, "publica").delete()
        assertEquals(Vault.Door.NEEDS_CODE, vault().unlock()); assertFalse(vault().run { newCode(); start() })
        assertNull(vault().rescue(other)); assertEquals(true, vault().rescue(code)); assertTrue(vault().ready)
    }

    @Test fun whatWasHiddenBeforeIsEncryptedAndKeepsItsPlace() = runBlocking {
        dir.mkdirs(); File(dir, "viejo").writeText(SECRET); File(dir, "roto").mkdirs()
        File(dir, "index.json").writeText("""[{"id":"viejo","name":"boda.jpg","mime":"image/jpeg","album":"Boda","at":3},{"id":"roto","name":"r.jpg","mime":"image/jpeg","album":"X","at":4}]""")
        val v = started()
        assertEquals(listOf(false, false), v.list().map { it.sealed })
        File(dir, "a-medias.age").writeText("x"); File(dir, "a-medias.mini").writeText("x") // cut while hiding
        assertEquals(1, v.upgrade()) // the one that cannot be read stays, and is said
        val e = v.list().first { it.sealed }
        assertEquals(listOf("boda.jpg", "Boda", 3L), listOf(e.name, e.album, e.hiddenAt)); assertEquals(2, v.list().size)
        assertFalse(File(dir, "viejo").exists()); assertFalse(File(dir, "a-medias.age").exists()); assertFalse(File(dir, "a-medias.mini").exists())
        assertFalse("boda" in File(dir, "index.json").readText())
        assertEquals(1, v.upgrade()); assertEquals(2, v.list().size)
        v.erase(v.list()); assertFalse(File(dir, "index.json").exists())
    }

    /** Two photos with one name and only one could be read: the original of the other must not be deleted. */
    @Test fun onlyWhatIsSafelyInIsReturned() = runBlocking {
        val v = started(); val good = photo(1, "IMG.jpg"); val bad = photo(2, "IMG.jpg").copy(uri = Uri.parse("content://x/2"))
        assertEquals(listOf(good), v.put(good, bad) { if (it == bad.uri) null else descriptor(SECRET) }.map { it.first })
        val e = v.list().single(); e.file.writeBytes(e.file.readBytes().dropLast(1).toByteArray())
        assertEquals(-1L, ParcelFileDescriptor.open(e.file, ParcelFileDescriptor.MODE_READ_ONLY).use { from ->
            ParcelFileDescriptor.open(File(context.cacheDir, "out"), ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_READ_WRITE).use { app.luma.gallery.data.Motor.abre(from.fd, it.fd, app.luma.gallery.data.Motor.semilla(v.code()!!.encodeToByteArray())!!) }
        })
    }

    @Test fun theDeskGoesStepByStep() {
        val state = GalleryState(); val v = vault(); val said = ArrayList<Int>(); var hidden = 0
        var confirm: (() -> Unit)? = null
        val desk = VaultDesk(v, state, CoroutineScope(Dispatchers.Main.immediate), { confirm = it }) { text, _ -> said += text }
        fun until(what: () -> Boolean) = compose.waitUntil(10_000) { org.robolectric.shadows.ShadowLooper.idleMainLooper(); what() }
        desk.open { hidden++ }
        assertNull(state.vaultStep); confirm!!(); until { state.vaultStep != null }
        val code = (state.vaultStep as VaultStep.Code).also { assertTrue(it.first) }.code
        desk.left(); assertNotNull(state.vaultStep) // writing it down elsewhere
        assertEquals(0, hidden); desk.written(); until { state.vaultOpen && hidden == 1 }; assertNull(state.vaultStep)
        desk.showCode(); assertEquals(VaultStep.Code(code, false), state.vaultStep)
        assertTrue(state.back()); assertTrue(state.vaultOpen); assertNull(state.vaultStep)
        desk.showCode(); desk.left(); assertFalse(state.vaultOpen); assertNull(state.vaultStep); assertFalse(v.isOpen); assertEquals(Page.ALBUMS, state.page)
        // Gone while it was opening: it does not stay open behind.
        desk.open(); confirm!!(); desk.left(); Thread.sleep(300); org.robolectric.shadows.ShadowLooper.idleMainLooper(); until { !v.isOpen }; assertFalse(state.vaultOpen)
        box.key = null; desk.open(); confirm!!(); until { state.vaultStep is VaultStep.Rescue }
        confirm = null; desk.rescue("nada"); confirm!!(); until { (state.vaultStep as? VaultStep.Rescue)?.wrong == true }
        desk.rescue(code); confirm!!(); until { state.vaultOpen }; assertEquals(1, hidden); assertTrue(said.isEmpty())
        state.go(Page.PHOTOS); assertFalse(state.vaultOpen); assertTrue(state.hidden.isEmpty())
    }

    @Test fun theScreens() {
        val step = androidx.compose.runtime.mutableStateOf<VaultStep?>(VaultStep.Code("ABCD-EF12-3456-789G-HJKM-NPQR-STVW", true)); var done = 0; var sent = ""
        val items = runBlocking { started().run { put(photo(1, "a.jpg"), photo(2, "b.jpg")); list() } }
        compose.setContent { LumaTheme(false) { androidx.compose.material3.Surface {
            step.value?.let { VaultCodeScreen(it, { done++ }, { c -> sent = c }) {} } ?: VaultScreen(items, emptySet(), {}, { null }, { done += 10 }) {}
        } } }
        compose.onNodeWithText("Ya lo anoté").assertIsNotEnabled()
        compose.onRoot().captureRoboImage("build/screenshots/boveda-codigo.png")
        compose.onNode(hasSetTextAction()).performTextInput("stvw"); compose.onNodeWithText("Ya lo anoté").performScrollTo().performClick(); assertEquals(1, done)
        step.value = VaultStep.Rescue(wrong = true)
        compose.onNodeWithText("Abrir la Bóveda").assertIsNotEnabled()
        compose.onNode(hasSetTextAction()).performTextInput("abcd ef12 3456 789g hjkm npqr stvw"); compose.onNodeWithText("Abrir la Bóveda").performClick()
        assertEquals("abcd ef12 3456 789g hjkm npqr stvw", sent)
        compose.onRoot().captureRoboImage("build/screenshots/boveda-rescate.png")
        step.value = null; compose.onNodeWithText("Ver el código de rescate").performClick(); assertEquals(11, done)
        compose.onRoot().captureRoboImage("build/screenshots/boveda.png")
    }

    private companion object { const val SECRET = "esto es una foto secreta" }
}
