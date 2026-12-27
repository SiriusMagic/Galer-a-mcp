package app.luma.gallery

import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import app.luma.gallery.data.Library
import app.luma.gallery.data.Media
import app.luma.gallery.data.Memories
import app.luma.gallery.data.Memory
import app.luma.gallery.data.Vault
import app.luma.gallery.ui.GalleryState
import app.luma.gallery.ui.Page
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneOffset

/** Memorias, Bóveda, new albums and safe folder names. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OrganizeTest {
    private fun at(date: LocalDate) = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    private fun item(id: Long, date: LocalDate, folder: String = "Camera") =
        Media(id, Uri.parse("content://media/$id"), "IMG_$id.jpg", folder, at(date) / 1000, false, takenAt = at(date))

    @Test fun memoriesOnThisDayAndMonths() {
        val today = LocalDate.of(2026, 11, 20)
        val lastYear = (1L..2L).map { item(it, LocalDate.of(2025, 11, 19)) }
        val november = (10L..16L).map { item(it, LocalDate.of(2026, 11, 1)) }
        val march = (20L..24L).map { item(it, LocalDate.of(2026, 3, 1)) }
        val built = Memories.build(lastYear + november + march, today, ZoneOffset.UTC)
        // 1 November 2026 is a Sunday: those seven photos are also a weekend memory (1.0).
        assertEquals(listOf(Memory.Kind.ON_THIS_DAY, Memory.Kind.MONTH, Memory.Kind.WEEKEND), built.map { it.kind })
        assertEquals(2025, built[0].year)
        assertEquals(2026 to 11, built[1].year to built[1].month)        // March has 5 items: not a month memory
        assertTrue(Memories.build(november.take(3), today, ZoneOffset.UTC).isEmpty())
    }

    @Test fun albumNamesAreSafeFolders() {
        assertEquals("Viaje a Quito", Library.safeName("  Viaje/a\\Quito  "))
        assertEquals("Luma", Library.safeName("../"))
        assertEquals(60, Library.safeName("x".repeat(100)).length)
        // Said under «Nuevo álbum» before anything is moved: names Android would change.
        assertFalse(Library.badAlbumName("")); assertFalse(Library.badAlbumName("Playa 2026")); assertFalse(Library.badAlbumName("Fotos. Mamá"))
        assertTrue(Library.badAlbumName("Viaje/Quito")); assertTrue(Library.badAlbumName("¿Qué?")); assertTrue(Library.badAlbumName(" .. "))
    }

    @Test fun hiddenFilesStayPrivateAndCanBeErased() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val box = FakeKeyBox(); val vault = Vault(context, box = box) { 7 }
        vault.newCode(); vault.start()
        val photo = item(1, LocalDate.of(2026, 1, 1))
        val added = vault.hide(listOf(photo to "image/jpeg"), { null }) { descriptor("bytes") }.map { it.second }
        assertEquals(1, added.size)
        assertTrue(added[0].file.path.startsWith(context.filesDir.path))  // inside Luma, not in the gallery
        assertEquals(listOf("IMG_1.jpg"), Vault(context, box = box).run { unlock(); list() }.map { it.name })
        assertEquals(1, vault.hide(listOf(photo to "image/jpeg"), { null }) { null }.size + 1) // unreadable: skipped, not half-saved
        vault.erase(added)
        assertTrue(vault.list().isEmpty())
        assertFalse(added[0].file.exists())
    }

    @Test fun newAlbumThenPickPhotosAndTheVaultLocksWhenLeft() {
        val state = GalleryState()
        state.show(listOf(item(1, LocalDate.of(2026, 1, 1))))
        state.startNewAlbum("Viajes")
        assertEquals(Page.PHOTOS, state.page); assertEquals("Viajes", state.target)
        assertTrue(state.back()); assertEquals(null, state.target); assertEquals(Page.ALBUMS, state.page)
        state.unlockVault(); assertTrue(state.vaultOpen); assertEquals(Page.VAULT, state.page)
        state.go(Page.PHOTOS); assertFalse(state.vaultOpen)
        state.unlockVault(); state.lockVault(); assertEquals(Page.ALBUMS, state.page)
    }
}
