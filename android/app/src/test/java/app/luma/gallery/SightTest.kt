package app.luma.gallery

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import app.luma.gallery.data.Media
import app.luma.gallery.data.Sight
import app.luma.gallery.data.SightDesk
import app.luma.gallery.data.SightLink
import app.luma.gallery.data.SightMark
import app.luma.gallery.data.SightModel
import app.luma.gallery.data.SightScan
import app.luma.gallery.data.SightState
import app.luma.gallery.data.SightStore
import app.luma.gallery.index.Phrase
import app.luma.gallery.ui.GalleryActions
import app.luma.gallery.ui.GalleryState
import app.luma.gallery.ui.LumaApp
import app.luma.gallery.ui.Page
import app.luma.gallery.ui.theme.LumaTheme
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** «Buscar por lo que se ve», with the real engine and an invented add-on: order, index, reading, phrase and screen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "es-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SightTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val folder = TemporaryFolder()
    private val day = 86_400_000L
    private fun m(id: Long, modified: Long = 5, video: Boolean = false, name: String = "f$id.jpg", taken: Long = id * day) =
        Media(id, Uri.parse("content://media/$id"), name, "Camera", taken / 1000, video, 1000 + id, 400, 300, takenAt = taken, modified = modified)

    /** A look that points to [axis], a little turned by [off]. */
    private fun look(axis: Int, off: Int = 0) = ByteArray(Sight.LOOK).also { it[axis] = 100; if (off > 0) it[700] = off.toByte() }

    private class Addon(var version: Int? = 1, val answer: (IntArray) -> ByteArray?) : SightModel {
        var photos = 0
        override suspend fun version() = version
        override suspend fun photo(pixels: IntArray): ByteArray? { photos++; yield(); return answer(pixels) }
        override suspend fun text(phrase: String): ByteArray? = null
    }
    private fun pixels(m: Media) = intArrayOf(m.id.toInt())

    @Test fun theClosestComeFirstAndTheFarOnesDoNot() {
        val media = (1L..5L).map { m(it) }
        val marks = mapOf("i1" to SightMark(1001, 5, look(0, 90)), "i2" to SightMark(1002, 5, look(0)), "i3" to SightMark(1003, 5, look(1)),
            "i4" to SightMark(1004, 4, look(0)), "i5" to SightMark(1005, 5, null)) // 4 changed since, 5 could not be read
        val r = Sight.rank(look(0), media, marks)
        assertEquals(listOf(2L, 1L), r.map { it.first.id })
        assertEquals(1f, r[0].second, 1e-4f); assertEquals(.743f, r[1].second, 1e-3f)
        assertEquals(emptyList<Any>(), Sight.rank(look(3), media, marks))
        assertEquals(emptyList<Any>(), Sight.rank(look(0), media, emptyMap()))
    }

    @Test fun manyPhotosAreRankedWholeAndOnlySomeShown() {
        val media = (1L..4500L).map { m(it) }
        val marks = media.associate { it.key to SightMark(it.size, 5, look(0, if (it.id == 4321L) 0 else 40)) }
        val r = Sight.rank(look(0), media, marks)
        assertEquals(Sight.MOST, r.size); assertEquals(4321L, r[0].first.id)
    }

    @Test fun eachPhotoIsReadOnceAndForgottenWhenItLeaves() = runBlocking {
        val file = File(folder.root, "s.bin"); val addon = Addon { look(it[0]) }
        fun scan() = SightScan(SightStore(file), addon, ::pixels)
        val media = (1L..40L).map { m(it, video = it == 3L) }
        val steps = ArrayList<Int>()
        assertEquals(SightScan.End.DONE, scan().run(media) { left, _ -> steps += left })
        assertEquals(40, addon.photos); assertEquals(40, steps.first()); assertEquals(0, steps.last())
        scan().run(media); assertEquals(40, addon.photos)
        scan().run(media.map { if (it.id == 7L) it.copy(modified = 9) else it }); assertEquals(41, addon.photos)
        val store = SightStore(file); store.keepOnly(media.drop(1))
        assertEquals(39, SightStore(file).marks().size); assertFalse("i1" in SightStore(file).marks())
        assertArrayEquals(look(8), SightStore(file).marks().getValue("i8").look)
    }

    @Test fun anotherModelStartsAgain() = runBlocking {
        val file = File(folder.root, "s.bin"); val addon = Addon { look(1) }; val media = listOf(m(1), m(2))
        SightScan(SightStore(file), addon, ::pixels).run(media)
        addon.version = 2
        SightScan(SightStore(file), addon, ::pixels).run(media)
        assertEquals(4, addon.photos); assertEquals(2, SightStore(file).model); assertEquals(2, SightStore(file).marks().size)
    }

    @Test fun aFileCutShortKeepsWhatWasWhole() = runBlocking {
        val file = File(folder.root, "s.bin"); val addon = Addon { look(it[0]) }; val media = (1L..5L).map { m(it) }
        SightScan(SightStore(file), addon, ::pixels).run(media)
        file.writeBytes(file.readBytes().let { it.copyOf(it.size - 300) })
        assertEquals(4, SightStore(file).marks().size)
        SightScan(SightStore(file), addon, ::pixels).run(media)
        val again = SightStore(file).marks()
        assertEquals(5, again.size); media.forEach { assertArrayEquals(look(it.id.toInt()), again.getValue(it.key).look) }
        file.writeBytes(ByteArray(50) { 7 }) // not ours: starts again, no crash
        assertTrue(SightStore(file).marks().isEmpty())
        SightScan(SightStore(file), addon, ::pixels).run(media); assertEquals(5, SightStore(file).marks().size)
    }

    @Test fun anAddonThatStopsAnsweringLeavesTheRestForLater() = runBlocking {
        val file = File(folder.root, "s.bin"); var n = 0
        val addon = Addon { if (++n > 3) null else look(1) }; val media = (1L..6L).map { m(it) }
        assertEquals(SightScan.End.NO_ANSWER, SightScan(SightStore(file), addon, ::pixels).run(media))
        assertEquals(3, SightStore(file).marks().size)
        assertEquals(SightScan.End.NO_ANSWER, SightScan(SightStore(file), Addon(null) { look(1) }, ::pixels).run(media))
        // A photo Android can't show is not asked for ever.
        assertEquals(SightScan.End.DONE, SightScan(SightStore(file), Addon { look(2) }, { if (it.id == 6L) null else pixels(it) }).run(media))
        assertNull(SightStore(file).marks().getValue("i6").look); assertEquals(0, SightScan(SightStore(file), addon, ::pixels).left(media).size)
    }

    @Test fun stoppingKeepsWhatWasDoneAndOnlyOneReadsAtATime() = runBlocking {
        val file = File(folder.root, "s.bin"); val media = (1L..30L).map { m(it) }; val store = SightStore(file)
        val slow = SightScan(store, Addon { look(1) }, ::pixels)
        lateinit var job: kotlinx.coroutines.Deferred<SightScan.End>
        var other: SightScan.End? = null
        job = async { slow.run(media) { left, _ -> if (left == 10) { other = SightScan(store, Addon { look(1) }, ::pixels).run(media); job.cancel() } } }
        try { job.await() } catch (_: CancellationException) { }
        assertEquals(SightScan.End.BUSY, other)
        assertTrue(SightStore(file).marks().size.toString(), SightStore(file).marks().size in 19..20)
        assertEquals(SightScan.End.DONE, slow.run(media)) // the lock was let go
    }

    @Test fun thumbnailsBecomeTheSquareTheModelSees() {
        val b = Bitmap.createBitmap(512, 384, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        val px = SightScan.pixels(b)
        assertEquals(256 * 256, px.size); assertTrue(px.all { it == Color.RED })
        assertEquals(256 * 256, SightScan.pixels(Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888)).size)
    }

    @Test fun thePhraseKeepsWhatIsSeenAndDropsTheRest() {
        val today = LocalDate.of(2025, 11, 20)
        fun look(t: String) = Phrase.parse(t, today).look
        assertEquals("perro en la playa", look("fotos de mi Perro en la playa de marzo 2024"))
        assertEquals("niño con piñata", look("Niño con piñata"))
        assertEquals("", look("videos de marzo")); assertEquals("", look("favoritas del verano pasado")); assertEquals("", look("de la"))
        assertEquals("el mar", "el " + look("fotos del mar")); assertNull(Phrase.parse("fotos del mar", today).from)
        assertEquals(LocalDate.of(2024, 3, 1), Phrase.parse("mar 2024", today).from); assertEquals(LocalDate.of(2024, 3, 1), Phrase.parse("mar de 2024", today).from)
    }

    @Test fun withoutTheAddonNothingIsAskedNorRead() = runBlocking {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        assertFalse(SightLink.installed(context))
        val desk = SightDesk.of(context); desk.on = true
        assertEquals(SightScan.End.DONE, desk.read(listOf(m(1))))
        assertEquals(0, desk.ready(listOf(m(1)))); assertNull(desk.search("perro", listOf(m(1)), emptySet()))
        val s = desk.state(listOf(m(1))); assertFalse(s.installed); assertEquals(1, s.left)
        desk.on = false
    }

    @Test fun theScreenOffersPreparesAndMixesWhatItFinds() {
        val dog = m(1, name = "IMG_1.jpg"); val named = m(2, name = "perro.jpg"); val other = m(3, name = "IMG_3.jpg")
        val asked = ArrayList<String>(); val read = ArrayList<Boolean>(); var store = 0
        val state = GalleryState().apply { show(listOf(other, named, dog)); sight = SightState(total = 3, left = 3) }
        compose.setContent { LumaTheme { LumaApp(state, true, {}, GalleryActions(searchSeen = { asked += it; listOf(dog, named) }, readSeen = { read += it },
            hideSight = { state.sight = state.sight.copy(hidden = true) }, openStore = { store++ })) } }
        compose.runOnIdle { state.go(Page.SEARCH) }
        compose.onNodeWithText("Abrir la Tienda").performClick(); assertEquals(1, store)
        compose.onRoot().captureRoboImage("build/screenshots/luma-ver-falta.png")
        compose.onNodeWithText("No, gracias").performClick()
        compose.onAllNodesWithText("Buscar por lo que se ve").assertCountEquals(0)
        compose.runOnIdle { state.sight = state.sight.copy(installed = true) }
        compose.onNodeWithText("Preparar").performClick(); assertEquals(listOf(true), read)
        compose.runOnIdle { state.sight = state.sight.copy(on = true, left = 1) }
        compose.onNodeWithText("Leídas 2 de 3").assertExists()
        compose.onRoot().captureRoboImage("build/screenshots/luma-ver-leyendo.png")
        compose.onNodeWithText("Detener").performClick(); assertEquals(listOf(true, false), read)
        compose.runOnIdle { state.query = "perro" }
        compose.waitForIdle(); compose.mainClock.advanceTimeBy(1000); compose.waitForIdle()
        assertEquals(listOf("perro"), asked)
        compose.runOnIdle { assertEquals(listOf(2L, 1L), state.hits.map { it.id }) } // by name first, no repeats
        compose.runOnIdle { state.query = "perros" }
        compose.runOnIdle { assertEquals(emptyList<Any>(), state.hits) } // what was found for another phrase does not stay
        compose.runOnIdle { state.query = "marzo" }
        compose.waitForIdle(); compose.mainClock.advanceTimeBy(1000); compose.waitForIdle(); assertFalse("marzo" in asked)
    }
}
