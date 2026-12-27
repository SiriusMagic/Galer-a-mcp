package app.luma.gallery

import android.net.Uri
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.matcher.ViewMatchers.isRoot
import app.luma.gallery.data.AlbumSort
import app.luma.gallery.data.ExifFacts
import app.luma.gallery.data.Media
import app.luma.gallery.data.Zoom
import app.luma.gallery.ui.GalleryActions
import app.luma.gallery.ui.GalleryState
import app.luma.gallery.ui.LumaApp
import app.luma.gallery.ui.Page
import app.luma.gallery.ui.theme.LumaTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Luma 1.0's screens with fake items: albums and their menu, bursts, places, years, trash days, details and tools. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "es-w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScreensMoreTest {
    @get:Rule val compose = createComposeRule()
    private val base = 1_763_000_000_000
    private val burst = (1L..3L).map { Media(it, Uri.parse("content://media/$it"), "IMG_$it.jpg", "Camera", base / 1000, false, takenAt = base + it * 300) }
    private val trip = (4L..6L).map { Media(it, Uri.parse("content://media/$it"), "viaje$it.jpg", "Viajes", base / 1000, false, takenAt = base - it * 86_400_000) }
    private val family = Media(7, Uri.parse("content://media/7"), "f.jpg", "Familia", base / 1000, false, takenAt = base - 400 * 86_400_000L)
    private val gone = Media(8, Uri.parse("content://media/8"), "old.jpg", "Camera", base / 1000, false, expiresAt = System.currentTimeMillis() / 1000 + 3 * 86_400)
    private val all = burst + trip + family

    @Test fun albumsCardMenuRenameAndSort() {
        val moved = ArrayList<Pair<Int, String>>()
        val state = GalleryState().apply { show(all, listOf(gone)) }
        compose.setContent { LumaTheme { LumaApp(state, true, {}, GalleryActions(trash = {}, moveAlbum = { _, items, to -> moved += items.size to (to ?: "-") })) } }
        compose.runOnIdle { state.go(Page.ALBUMS) }
        compose.onNodeWithText("Ráfagas").performScrollTo().assertExists()
        compose.onNodeWithText("Lugares").assertExists()
        onView(isRoot()).captureRoboImage("build/screenshots/luma-albums-1.0.png")
        compose.onNodeWithText("Viajes").performTouchInput { longClick() }
        compose.onNodeWithText("Renombrar").assertExists()                       // typing a name: AlbumDialogsTest
        compose.onNodeWithText("Fusionar con…").performClick()
        compose.onNode(androidx.compose.ui.test.hasText("Familia") and androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.isDialog())).performClick()
        assertEquals(listOf(3 to "Familia"), moved)
        compose.onNodeWithText("Viajes").performTouchInput { longClick() }
        compose.onNodeWithText("Mover a Otros").performClick()
        // The floating bar covers the bottom: the card is brought up to the middle before touching it.
        compose.onNodeWithText("Otros álbumes").performScrollTo()
        compose.onNodeWithText("Ráfagas").performTouchInput { down(center); moveBy(androidx.compose.ui.geometry.Offset(0f, -400f)); up() }
        compose.onNodeWithText("Otros álbumes").performClick()
        compose.onNodeWithText("Viajes").assertExists()
        compose.runOnIdle { state.back() }
        compose.onNodeWithContentDescription("Ordenar álbumes").performClick()
        compose.onNodeWithText("Por nombre").performClick()
        assertEquals(AlbumSort.NAME, state.albumPrefs.sort)
        // «Eliminar álbum» › «Quitar solo el álbum»: the photos move out of it (to no album), none goes to the trash.
        compose.onNodeWithText("Familia").performTouchInput { longClick() }
        compose.onNodeWithText("Eliminar álbum").performClick()
        compose.onNodeWithText("Eliminar también las fotos").assertExists()
        compose.onNodeWithText("Quitar solo el álbum", substring = true).performClick()
        assertEquals(listOf(3 to "Familia", 1 to "-"), moved)
    }

    @Test fun burstKeepsOnlyTheTickedShot() {
        val trashed = ArrayList<List<Media>>()
        val state = GalleryState().apply { show(all) }
        compose.setContent { LumaTheme { LumaApp(state, true, {}, GalleryActions(trash = { trashed += it })) } }
        compose.runOnIdle { state.go(Page.BURSTS) }
        compose.onNodeWithText("3 fotos", substring = true).performClick()
        onView(isRoot()).captureRoboImage("build/screenshots/luma-burst.png")
        compose.onNodeWithText("Conservar solo estas").performClick()
        assertEquals(listOf(listOf(burst[0], burst[2])), trashed)
        compose.runOnIdle { state.openBurst(state.bursts.single().id) }
        compose.onNodeWithText("Conservar todas").performClick()
        compose.runOnIdle { assertTrue("kept=${state.keptBursts} burst=${state.burst} page=${state.page} n=${state.bursts.size}", state.bursts.isEmpty()) }
        compose.onNodeWithText("Sin ráfagas").assertExists()
    }

    @Test fun twinsAreSearchedChosenAndCleaned() {
        val trashed = ArrayList<List<Media>>()
        val same = app.luma.gallery.data.Twin("e1", listOf(trip[0], trip[1]), true); val similar = app.luma.gallery.data.Twin("s1", burst.reversed(), false)
        val state = GalleryState().apply { show(all) }
        compose.setContent { LumaTheme { LumaApp(state, true, {}, GalleryActions(trash = { trashed += it }, findTwins = { p -> p(3, 9); listOf(same, similar) })) } }
        compose.runOnIdle { state.go(Page.ALBUMS) }
        compose.onNodeWithText("Duplicadas y parecidas").performScrollTo().performClick()
        compose.onNodeWithText("Iguales").assertDoesNotExist()
        compose.onNodeWithText("Buscar").performClick()
        compose.onNodeWithText("Buscar de nuevo").assertExists()
        onView(isRoot()).captureRoboImage("build/screenshots/luma-twins.png")
        compose.onNodeWithText("Dejar una de cada", substring = true).performClick()
        assertEquals(listOf(listOf(trip[1])), trashed) // the look-alikes are not touched
        compose.runOnIdle { state.openTwin("s1") }
        compose.onNodeWithText("Conservar solo estas").performClick()
        assertEquals(listOf(burst[1], burst[0]), trashed.last()) // the best one (first) starts ticked
        compose.runOnIdle { state.openTwin("s1") }
        compose.onNodeWithText("Conservar todas").performClick()
        compose.onNodeWithText("Parecidas").assertDoesNotExist()
    }

    @Test fun placesYearsAndTrashDays() {
        var asked = false
        val state = GalleryState().apply { show(all, listOf(gone)); places = mapOf(trip[0].key to (-0.22 to -78.5), trip[1].key to (-0.21 to -78.49)) }
        compose.setContent { LumaTheme { LumaApp(state, true, {}, GalleryActions(trash = {}, askLocation = { asked = true })) } }
        compose.runOnIdle { state.go(Page.PLACES) }
        compose.onNodeWithText("Permitir ubicación de fotos").performClick()
        assertTrue(asked)
        compose.onNodeWithText("0.25° S, 78.45° O").assertExists()
        onView(isRoot()).captureRoboImage("build/screenshots/luma-places.png")
        compose.onNodeWithText("0.25° S, 78.45° O").performClick()
        compose.runOnIdle { assertEquals(2, state.visible.size) }
        compose.runOnIdle { state.go(Page.PHOTOS); state.zoom = Zoom.COVERS }
        compose.onNodeWithText("Años").assertExists()
        onView(isRoot()).captureRoboImage("build/screenshots/luma-years.png")
        compose.runOnIdle { state.zoom = Zoom.DAY; state.go(Page.TRASH) }
        compose.onNodeWithText("3 días").assertExists()
    }

    @Test fun detailsShowTheCameraData() {
        val state = GalleryState().apply { show(all) }
        val exif = ExifFacts(make = "Acme", model = "X1", aperture = 1.8, exposure = 0.008, iso = 200, focal = 4.7, focal35 = 26, flash = 0x10, whiteBalance = 0)
        compose.setContent { LumaTheme { LumaApp(state, true, {}, GalleryActions(exif = { exif })) } }
        compose.runOnIdle { state.viewing = trip[0] }
        compose.onNodeWithContentDescription("Más").performClick()
        compose.onNodeWithText("Detalles").performClick()
        compose.onNodeWithText("f/1.8").assertExists(); compose.onNodeWithText("1/125 s").assertExists()
        compose.onNodeWithText("4.7 mm · 26 mm (35 mm)").assertExists(); compose.onNodeWithText("Apagado").assertExists()
        compose.onNode(androidx.compose.ui.test.isDialog()).captureRoboImage("build/screenshots/luma-details-exif.png")
    }

    @Test fun editorHasWatermarkAndEraseAndAsksHowToSave() {
        val photo = android.graphics.Bitmap.createBitmap(800, 600, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF2A4F7A.toInt()) }
        val e = app.luma.gallery.ui.edit.EditorState(kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined), kotlinx.coroutines.Dispatchers.Unconfined)
        e.start(photo, base)
        var saved: app.luma.gallery.data.SaveMode? = null
        compose.setContent { LumaTheme(dark = true) { app.luma.gallery.ui.edit.EditorScreen(e, {}, saveMode = null) { _, m -> saved = m; true } } }
        compose.onNodeWithText("Marca de agua").performScrollTo().performClick()
        compose.onNodeWithText("Abajo a la izquierda").assertExists()
        onView(isRoot()).captureRoboImage("build/screenshots/luma-edit-watermark.png")
        compose.onNodeWithContentDescription("Aplicar").performClick()
        compose.onNodeWithContentDescription("Guardar").performClick()
        compose.onNodeWithText("¿Cómo guardar?").assertExists()
        compose.onNodeWithText("Copia nueva").performClick()
        compose.runOnIdle { assertEquals(app.luma.gallery.data.SaveMode.COPY, saved) }
    }

    @Test fun selectionOffersCollageSlideshowAndScan() {
        val state = GalleryState().apply { show(all) }
        compose.setContent { LumaTheme { LumaApp(state, true, {}, GalleryActions(trash = {})) } }
        compose.runOnIdle { state.select(trip[0]); state.select(trip[1]) }
        compose.onNodeWithContentDescription("Más").performClick()
        compose.onNodeWithText("Collage").performClick()
        compose.runOnIdle { assertEquals(2, state.collage?.size) }
        compose.onNodeWithText("Fondo negro").assertExists()
        onView(isRoot()).captureRoboImage("build/screenshots/luma-collage.png")
        compose.runOnIdle { state.collage = null; state.trimming = Media(9, Uri.parse("content://media/9"), "v.mp4", "Camera", 1, true, durationMs = 12_000) }
        compose.onNodeWithText("Guardar recorte").assertIsNotEnabled()
        compose.onAllNodesWithText("Exportar GIF (máx. 5 s)").onFirst().assertExists()
    }
}
