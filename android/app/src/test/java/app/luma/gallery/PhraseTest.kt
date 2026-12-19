package app.luma.gallery

import app.luma.gallery.index.Phrase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** «Buscar con una frase»: dates, types and words, in Spanish and English. */
class PhraseTest {
    private val today = LocalDate.of(2025, 11, 20)
    private fun q(text: String) = Phrase.parse(text, today)

    @Test fun datesFromWords() {
        assertEquals(LocalDate.of(2024, 3, 1), q("fotos de marzo de 2024").from); assertEquals(LocalDate.of(2024, 3, 31), q("marzo 2024").to)
        assertEquals(LocalDate.of(2025, 3, 1), q("marzo").from)                       // the last March that has started
        assertEquals(LocalDate.of(2024, 12, 1), q("diciembre").from)
        assertEquals(LocalDate.of(2024, 1, 1), q("el año pasado").from); assertEquals(LocalDate.of(2024, 12, 31), q("last year").to)
        assertEquals(LocalDate.of(2025, 6, 1), q("verano").from); assertEquals(LocalDate.of(2024, 6, 1), q("verano pasado").from)
        assertEquals(today.minusDays(1), q("ayer").from); assertEquals(today, q("today").to)
        assertEquals(LocalDate.of(2025, 10, 1), q("el mes pasado").from)
        assertEquals(LocalDate.of(2025, 1, 1), q("este año").from)
    }

    @Test fun typesFavoritesAndWords() {
        val v = q("videos de WhatsApp en enero")
        assertEquals(Phrase.Type.VIDEO, v.type); assertEquals(listOf("whatsapp"), v.words); assertEquals(1, v.from!!.monthValue)
        assertTrue(q("mis favoritas").favorites); assertTrue(q("capturas de pantalla").screenshots)
        assertEquals(listOf("pantalla"), q("capturas de pantalla").words)
        assertEquals(Phrase.Type.PHOTO, q("photos from the beach").type); assertEquals(listOf("beach"), q("photos from the beach").words)
        assertEquals(listOf("cumpleanos", "ana"), q("Cumpleaños de Ana").words)
    }
}
