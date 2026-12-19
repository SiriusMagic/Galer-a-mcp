package app.luma.gallery

import android.net.Uri
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.matcher.ViewMatchers.isRoot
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

/** Memories (take out, PDF, collage), PDF order, the year cover slide, the presentation's look, QR, the widget switch, Live. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "es-w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScreensOneZeroTest {
    @get:Rule val compose = createComposeRule()
    private val day = 86_400_000L
    private val now = System.currentTimeMillis()
    private fun m(id: Long, folder: String, taken: Long) = Media(id, Uri.parse("content://media/$id"), "f$id.jpg", folder, taken / 1000, false, takenAt = taken)
    // Today one year ago (an «on this day» memory with three photos) and two photos of this year.
    private val old = (1L..3L).map { m(it, "Camera", now - 365 * day + it * 60_000) }
    private val recent = (4L..5L).map { m(it, "Viajes", now - it * day) }
    private val all = old + recent

    @Test fun memoryPhotosCanBeTakenOutAndExported() {
        val state = GalleryState().apply { show(all) }
        compose.setContent { LumaTheme { LumaApp(state, true, {}, GalleryActions(trash = {})) } }
        compose.runOnIdle { state.go(Page.MEMORIES); state.openMemory(state.memories.first().id); state.select(old[0]) }
        compose.onNodeWithContentDescription("Más").performClick()
        compose.onNodeWithText("Quitar de esta memoria").performClick()
        compose.runOnIdle { assertEquals(2, state.visible.size); assertEquals(5, state.media.size) }
        compose.onNodeWithContentDescription("Exportar a PDF").performClick()
        compose.runOnIdle { assertEquals(2, state.pdfPages?.size) }
        compose.onNodeWithText("Crear PDF").assertExists()
        compose.runOnIdle { state.pdfPages = null }
        compose.onNodeWithContentDescription("Collage").performClick()
        compose.runOnIdle { assertEquals(2, state.collage?.size) }
    }

    @Test fun pdfPagesAreOrderedBeforeMakingIt() {
        var made: List<Media>? = null
        val state = GalleryState().apply { show(all); pdfPages = recent }
        compose.setContent { LumaTheme { LumaApp(state, true, {}, GalleryActions(pdf = { made = it; true })) } }
        compose.onNodeWithText("Mantén ≡", substring = true).assertExists()
        onView(isRoot()).captureRoboImage("build/screenshots/luma-pdf-order.png")
        compose.onAllNodesWithContentDescription("Bajar").onFirst().performClick()
        compose.onNodeWithText("Crear PDF").performClick()
        compose.runOnIdle { assertEquals(listOf("i5", "i4"), made?.map { it.key }); assertEquals(null, state.pdfPages) }
    }

    @Test fun slidingAYearCardChangesItsCover() {
        val state = GalleryState().apply { show(all); zoom = Zoom.COVERS }
        compose.setContent { LumaTheme { LumaApp(state, true, {}, GalleryActions()) } }
        val year = state.years.last()
        compose.onNodeWithText(year.year.toString()).performScrollTo().performTouchInput { swipeLeft() }
        compose.runOnIdle { assertTrue(state.albumPrefs.covers["year:${year.year}"] != year.cover.key) }
    }

    @Test fun presentationHasThemeAndShape() {
        // The show runs frame after frame: the test's clock moves only when told.
        compose.mainClock.autoAdvance = false
        val state = GalleryState().apply { show(all); slideshow = recent }
        compose.setContent { LumaTheme { LumaApp(state, true, {}, GalleryActions()) } }
        compose.mainClock.advanceTimeBy(500)
        compose.onNode(androidx.compose.ui.test.isDialog()).performClick()
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithText("Película").performClick()
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithText("9:16").performClick()
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithText("Pantalla").assertExists()
    }

    @Test fun qrResultOpensOrCopies() {
        var opened = ""
        val state = GalleryState().apply { show(all) }
        compose.setContent { LumaTheme { LumaApp(state, true, {}, GalleryActions(readQr = { "https://example.org" }, openUri = { opened = it })) } }
        compose.runOnIdle { state.viewing = recent[0] }
        compose.onNodeWithContentDescription("Más").performClick()
        compose.onNodeWithText("Leer código QR").performClick()
        compose.onNodeWithText("https://example.org").assertExists()
        compose.onNodeWithText("Abrir").performClick()
        compose.runOnIdle { assertEquals("https://example.org", opened); assertEquals(null, state.qr) }
    }

    @Test fun widgetSwitchInSettings() {
        var on = true
        val state = GalleryState().apply { show(all) }
        compose.setContent { LumaTheme { LumaApp(state, true, {}, GalleryActions(widgetOn = { on }, setWidgetOn = { on = it })) } }
        compose.runOnIdle { state.go(Page.SETTINGS) }
        compose.onNodeWithText("Widget «Foto destacada»").performClick()
        compose.runOnIdle { assertEquals(false, on) }
    }

    @Test fun editingAMotionPhotoWarnsFirstAndCropSuggests() {
        val photo = android.graphics.Bitmap.createBitmap(600, 400, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF223344.toInt()) }
        val e = app.luma.gallery.ui.edit.EditorState(kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined), kotlinx.coroutines.Dispatchers.Unconfined)
        e.start(photo, now)
        var saved = 0
        compose.setContent { LumaTheme(dark = true) { app.luma.gallery.ui.edit.EditorScreen(e, {}, app.luma.gallery.data.SaveMode.COPY, motion = true) { _, _ -> saved++; true } } }
        compose.onNodeWithText("Recortar").performScrollTo().performClick()
        compose.onNodeWithText("Ampliar").performClick()
        compose.runOnIdle { assertEquals(720 to 480, e.picture?.let { it.width to it.height }) }      // 10 % more on each side, mirrored
        compose.onNodeWithText("Encuadre").performClick()
        compose.onNodeWithContentDescription("Aplicar").performClick()
        compose.onNodeWithContentDescription("Guardar").performClick()
        compose.onNodeWithText("Esta foto tiene movimiento").assertExists()
        compose.runOnIdle { assertEquals(0, saved) }
        compose.onNodeWithText("Guardar").performClick()
        compose.runOnIdle { assertEquals(1, saved) }
    }
}
