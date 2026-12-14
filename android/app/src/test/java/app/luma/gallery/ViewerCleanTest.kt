package app.luma.gallery

import android.net.Uri
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import app.luma.gallery.data.Media
import app.luma.gallery.ui.screens.Viewer
import app.luma.gallery.ui.screens.ViewerActions
import app.luma.gallery.ui.theme.LumaTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** One tap on the photo clears the viewer (back, date, bottom bar); another tap brings everything back. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "es-w411dp-h891dp-xhdpi")
class ViewerCleanTest {
    @get:Rule val compose = createComposeRule()
    private val photo = Media(1L, Uri.parse("content://media/1"), "foto1.jpg", "Camera", 1L, isVideo = false,
        takenAt = 1_763_000_000_000)
    private val actions = ViewerActions(favorite = {}, share = {}, edit = {}, delete = {})

    private fun tapPhoto() {
        compose.onNodeWithContentDescription("foto1.jpg").performTouchInput { click(center) }
        // A single tap waits a moment to be sure it is not a double tap.
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
    }

    @Test fun oneTapHidesAndShowsTheButtons() {
        compose.setContent { LumaTheme(dark = true) { Viewer(listOf(photo), photo, emptySet(), actions, {}, {}) } }
        compose.onNodeWithContentDescription("Volver").assertExists()
        compose.onNodeWithContentDescription("Compartir").assertExists()
        tapPhoto()
        compose.onNodeWithContentDescription("Volver").assertDoesNotExist()
        compose.onNodeWithContentDescription("Compartir").assertDoesNotExist()
        tapPhoto()
        compose.onNodeWithContentDescription("Volver").assertExists()
        compose.onNodeWithContentDescription("Compartir").assertExists()
    }
}
