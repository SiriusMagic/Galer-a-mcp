package app.luma.gallery

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ApplicationProvider
import app.luma.gallery.data.Media
import app.luma.gallery.data.Motor
import app.luma.gallery.data.TwinIndex
import app.luma.gallery.data.TwinMark
import app.luma.gallery.data.TwinScan
import app.luma.gallery.data.Twins
import app.luma.gallery.ui.GalleryState
import app.luma.gallery.ui.Page
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** «Duplicadas y parecidas» with the real engine: rules, index, reading, and what must never be offered for deletion. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TwinsTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val day = 86_400_000L
    private fun m(id: Long, size: Long = 1000 + id, folder: String = "Fotos", video: Boolean = false, taken: Long = id * day, w: Int = 400, h: Int = 300, modified: Long = 5, name: String = "f$id.jpg") =
        Media(id, Uri.parse("content://media/$id"), name, folder, taken / 1000, video, size, w, h, takenAt = taken, modified = modified)

    /** A scene of coloured discs, different for each [seed]. */
    private fun scene(seed: Int, w: Int = 256, h: Int = 192, light: Int = 0): Bitmap {
        val r = java.util.Random(seed * 7919L); val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val c = Canvas(b)
        fun color() = Color.rgb((r.nextInt(220) + light).coerceAtMost(255), (r.nextInt(220) + light).coerceAtMost(255), (r.nextInt(220) + light).coerceAtMost(255))
        c.drawColor(color())
        repeat(25) { c.drawCircle(r.nextFloat() * w, r.nextFloat() * h, (0.05f + r.nextFloat() * .2f) * w, Paint().apply { this.color = color() }) }
        return b
    }
    private fun print(b: Bitmap) = TwinScan.print(b)!!

    /** Files in memory behind the scan; counts what is read. */
    private inner class Phone(val pictures: Map<Long, Bitmap> = emptyMap(), val files: Map<Long, ByteArray> = emptyMap()) {
        val index = TwinIndex(context)
        var looked = 0; val read = ArrayList<Pair<Long, Long>>()
        val scan = TwinScan(index, { m -> synchronized(this) { looked++ }; pictures[m.id]?.let(::print) }, { m, limit ->
            synchronized(this) { read += m.id to limit }
            files[m.id]?.let { bytes ->
                val f = File.createTempFile("twin", null).apply { writeBytes(bytes) }
                ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY).use { p -> Motor.hash(p.fd, limit).also { assertTrue(p.fileDescriptor.valid()) } }.also { f.delete() }
            }
        })
    }

    @Test fun findsCopiesAndLookAlikesAndLeavesTheRest() = runBlocking {
        val phone = Phone(mapOf(1L to scene(1), 2L to scene(1), 3L to scene(1, 128, 96, light = 8), 4L to scene(2), 5L to scene(3)),
            mapOf(1L to ByteArray(700) { 1 }, 2L to ByteArray(700) { 1 }, 4L to ByteArray(700) { 2 }))
        val media = listOf(m(1, 700), m(2, 700, folder = "Camera"), m(3, 300, w = 128, h = 96), m(4, 700), m(5))
        val steps = ArrayList<Pair<Int, Int>>()
        val twins = Twins.find(media, phone.scan.run(media) { d, t -> steps += d to t })
        assertEquals(listOf(true to listOf(2L, 1L), false to listOf(2L, 3L)), twins.map { it.same to it.items.map(Media::id) })
        assertEquals(700L, twins[0].extra)
        assertEquals(listOf(1L), Twins.leftovers(twins).map { it.id }) // never a look-alike
        assertEquals(0 to 8, steps.first()); assertEquals(8 to 8, steps.last())
        assertTrue(steps.zipWithNext().all { (a, b) -> a.first <= b.first })
    }

    @Test fun readsEachPhotoOnceAndAgainOnlyIfItChanged() = runBlocking {
        val phone = Phone(mapOf(1L to scene(1), 2L to scene(2)))
        val media = listOf(m(1), m(2))
        phone.scan.run(media); assertEquals(2, phone.looked)
        phone.scan.run(media); assertEquals(2, phone.looked)
        phone.scan.run(listOf(media[0].copy(modified = 6), media[1])); assertEquals(3, phone.looked)
        // What left the gallery (deleted, or in the vault) is forgotten.
        phone.scan.run(listOf(media[1])); assertEquals(setOf("i2"), phone.index.read().keys)
    }

    @Test fun aWholeFileIsReadOnlyWhenItsStartMatches() = runBlocking {
        val big = ByteArray(400_000) { (it % 97).toByte() }
        val other = big.clone().also { it[399_999] = 9 }
        val early = big.clone().also { it[0] = 9 }
        val phone = Phone(files = mapOf(1L to big, 2L to big.clone(), 3L to other, 4L to early))
        val media = (1L..4L).map { m(it, 400_000, video = true) } + m(5, 77, video = true)
        val twins = Twins.find(media, phone.scan.run(media))
        assertEquals(listOf(setOf(1L, 2L)), twins.map { t -> t.items.map { it.id }.toSet() })
        assertEquals(setOf(1L, 2L, 3L), phone.read.filter { it.second == Long.MAX_VALUE }.map { it.first }.toSet())
        assertTrue(phone.read.none { it.first == 5L }); assertEquals(0, phone.looked) // videos are only compared by content
    }

    @Test fun whatCannotBeReadIsNeverACopy() = runBlocking {
        val phone = Phone()
        val media = listOf(m(1, 700), m(2, 700), m(3, 0), m(4, 0))
        assertTrue(Twins.find(media, phone.scan.run(media)).isEmpty())
        assertTrue(phone.read.none { it.first > 2 })
    }

    @Test fun aChangedFileIsNoLongerACopy() {
        val hash = ByteArray(32) { 1 }
        val marks = listOf(1L, 2L).associate { "i$it" to TwinMark(700, 5, full = hash) }
        assertEquals(1, Twins.find(listOf(m(1, 700), m(2, 700)), marks).size)
        assertTrue(Twins.find(listOf(m(1, 700), m(2, 700, modified = 6)), marks).isEmpty())
        assertTrue(Twins.find(listOf(m(1, 700), m(2, 701)), marks).isEmpty())
        assertTrue("the same photo listed twice is not a copy", Twins.find(listOf(m(1, 700), m(1, 700)), marks).isEmpty())
    }

    @Test fun keepsTheFavoriteThenTheCamerasThenTheBiggest() {
        val hash = ByteArray(32) { 1 }; val marks = (1L..3L).associate { "i$it" to TwinMark(700, 5, full = hash) }
        val media = listOf(m(1, 700), m(2, 700, folder = "Camera"), m(3, 700))
        assertEquals(2L, Twins.find(media, marks).single().best.id)
        assertEquals(3L, Twins.find(media, marks, favorites = setOf("i3")).single().best.id)
        assertEquals(listOf(5L, 4L), listOf(m(4, 10, w = 10, h = 10), m(5, 5, w = 20, h = 20)).sortedWith(Twins.ranking(emptySet())).map { it.id })
    }

    @Test fun aBurstIsLeftToBurstsAndScreenshotsNeedToBeAlmostTheSame() {
        val p = print(scene(1)); val near = print(scene(1, light = 12))
        val marks = (1L..3L).associate { "i$it" to TwinMark(1000 + it, 5, print = if (it == 3L) near else p) }
        val burst = (1L..3L).map { m(it, folder = "Camera", taken = 5 * day + it * 300) }
        assertTrue(Twins.find(burst, marks).isEmpty())
        assertEquals(3, Twins.find((1L..3L).map { m(it) }, marks).single().items.size)
        assertEquals(setOf(1L, 2L), Twins.find((1L..3L).map { m(it, folder = "Screenshots") }, marks).single().items.map { it.id }.toSet())
    }

    @Test fun keptWholeComesBackOnlyWithANewPhoto() {
        val p = print(scene(1)); val marks = (1L..3L).associate { "i$it" to TwinMark(1000 + it, 5, print = p) }
        val two = Twins.find(listOf(m(1), m(2)), marks).single()
        assertTrue(Twins.find(listOf(m(2), m(1)), marks, kept = setOf(two.id)).isEmpty())
        assertEquals(1, Twins.find((1L..3L).map { m(it) }, marks, kept = setOf(two.id)).size)
        assertNotEquals(two.id, Twins.id(two.items, same = true))
    }

    @Test fun theIndexSurvivesDamage() {
        val index = TwinIndex(context); val file = File(context.filesDir, "twins.bin")
        index.write(mapOf("i1" to TwinMark(1, 2, print = ByteArray(128) { 3 }), "v2" to TwinMark(4, 5, head = ByteArray(32) { 6 }, full = ByteArray(32) { 7 })))
        val back = index.read()
        assertArrayEquals(ByteArray(128) { 3 }, back.getValue("i1").print); assertNull(back.getValue("i1").head); assertArrayEquals(ByteArray(32) { 7 }, back.getValue("v2").full)
        val good = file.readBytes(); val r = java.util.Random(4)
        repeat(300) {
            file.writeBytes(good.copyOf(r.nextInt(good.size + 1)).also { b -> if (b.isNotEmpty()) b[r.nextInt(b.size)] = r.nextInt().toByte() })
            Twins.find(listOf(m(1), m(2)), index.read())
        }
        file.delete(); assertTrue(index.read().isEmpty())
    }

    @Test fun stoppingKeepsWhatWasRead() = runBlocking {
        val phone = Phone((1L..40L).associateWith { scene(it.toInt(), 32, 24) })
        val media = (1L..40L).map { m(it) }
        val stopped = runCatching { phone.scan.run(media) { d, _ -> if (d >= 16) throw CancellationException() } }
        assertTrue(stopped.exceptionOrNull() is CancellationException)
        assertEquals(16, phone.index.read().values.count { it.print != null })
        phone.scan.run(media); assertEquals(40, phone.looked)
    }

    @Test fun theEngineRefusesWhatDoesNotFit() {
        assertNull(Motor.print(IntArray(3), 2, 2)); assertNull(Motor.print(IntArray(4), -2, -2)); assertNull(Motor.print(IntArray(0), 0, 0))
        assertNull(Motor.hash(-1)); assertNull(Motor.hash(999_999))
        assertNotNull(Motor.alike(emptyList(), LongArray(0), BooleanArray(0)))
        assertNull(Motor.alike(listOf(ByteArray(128)), LongArray(2), BooleanArray(1)))
    }

    @Test fun aDeletedPhotoLeavesItsGroupAndBackCloses() {
        val hash = ByteArray(32); val media = (1L..3L).map { m(it, 700) }
        val found = Twins.find(media, (1L..3L).associate { "i$it" to TwinMark(700, 5, full = hash) })
        var saved = emptySet<String>()
        val state = GalleryState(saveKeptTwins = { saved = it }).apply { show(media); go(Page.TWINS) }
        assertNull(state.twins); state.showTwins(found); assertEquals(3, state.twins!!.single().items.size)
        state.show(media.drop(1)); assertEquals(2, state.twins!!.single().items.size)
        state.openTwin(found.single().id); assertTrue(state.back()); assertNull(state.twin); assertEquals(Page.TWINS, state.page)
        state.back(); assertEquals(Page.ALBUMS, state.page)
        state.keepTwin(found.single().id); assertTrue(state.twins!!.isEmpty()); assertEquals(setOf(found.single().id), saved)
        state.showTwins(found); state.show(media.take(1)); assertTrue(state.twins!!.isEmpty())
    }
}
