package app.luma.gallery

import android.net.Uri
import app.luma.gallery.data.Media
import app.luma.gallery.index.ContentSearch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Search by file name or album: every word must match, accents ignored, stop words ignored. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ContentSearchTest {
    private fun item(id: Long, name: String, folder: String, date: Long) = Media(id, Uri.parse("content://media/$id"), name, folder, date, false)
    private val trip = item(1, "IMG_1.jpg", "Viaje a Quito", 30)
    private val receipt = item(2, "Cumpleaños_recibo.jpg", "WhatsApp Images", 20)
    private val dog = item(3, "perro.jpg", "Camera", 10)
    private val media = listOf(trip, receipt, dog)

    @Test fun matchesEveryWordOfTheNameOrAlbumAccentsIgnored() {
        assertEquals(listOf(trip), ContentSearch.search("quito", media).map { it.media })
        assertEquals(listOf(trip), ContentSearch.search("viaje quito", media).map { it.media })   // album words
        assertEquals(listOf(receipt), ContentSearch.search("CUMPLEANOS recibo", media).map { it.media })
        assertEquals(listOf(dog), ContentSearch.search("perro", media).map { it.media })
        assertEquals(listOf("cumpleanos", "recibo"), ContentSearch.search("cumpleaños recibo", media).single().why)
        assertTrue(ContentSearch.search("playa", media).isEmpty())                               // nothing reads the picture
        assertTrue(ContentSearch.search("de la", media).isEmpty())                               // only stop words
    }
}
