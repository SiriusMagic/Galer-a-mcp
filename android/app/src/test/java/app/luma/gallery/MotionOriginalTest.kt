package app.luma.gallery

import android.net.Uri
import app.luma.gallery.data.Media
import app.luma.gallery.data.MediaWriter
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

/** «Quitar movimiento» over the original keeps the motion photo first, so «Restaurar original» brings its video back. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MotionOriginalTest {
    @Test fun replacingAMotionPhotoKeepsItFirst() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val uri = Uri.parse("content://media/external/images/media/77")
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 1, 2, 3, 0xFF.toByte(), 0xD9.toByte())
        val mp4 = byteArrayOf(0, 0, 0, 16) + "ftypisom".toByteArray() + ByteArray(8)
        val motion = jpeg + mp4
        val written = ByteArrayOutputStream()
        shadowOf(context.contentResolver).registerInputStream(uri, ByteArrayInputStream(motion))
        shadowOf(context.contentResolver).registerOutputStream(uri, written)
        val writer = MediaWriter(context)
        val item = Media(77, uri, "PXL_MP.jpg", "Camera", 1_700_000_000, false, takenAt = 1_700_000_000_000)
        assertTrue(writer.still(item, replace = true))
        assertArrayEquals(motion, writer.originals.read(item.key))                  // the motion photo is kept…
        assertArrayEquals(jpeg, written.toByteArray())                               // …and only then the still is written
        writer.originals.forget(item.key)
    }
}
