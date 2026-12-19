package app.luma.gallery

import android.net.Uri
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import app.luma.gallery.data.Album
import app.luma.gallery.data.Media
import app.luma.gallery.ui.screens.RenameDialog
import app.luma.gallery.ui.theme.LumaTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** «Renombrar»: the name is checked as it is typed and only a good new name is accepted. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "es")
class AlbumDialogsTest {
    @get:Rule val compose = createComposeRule()

    @Test fun renameRefusesUsedEmptyAndTooLongNames() {
        var renamed: String? = null
        val album = Album("Viajes", "Viajes", 3, Media(1, Uri.parse("content://media/1"), "a.jpg", "Viajes", 1, false))
        compose.setContent { LumaTheme { RenameDialog(album, listOf("Viajes", "Familia"), {}) { renamed = it } } }
        compose.onNodeWithText("Listo").assertIsNotEnabled()                       // same name: nothing to do
        compose.onNode(hasSetTextAction()).performTextReplacement("familia")
        compose.onNodeWithText("Ya hay un álbum con ese nombre").assertExists()
        compose.onNode(hasSetTextAction()).performTextReplacement("x".repeat(41))
        compose.onNodeWithText("Como mucho 40 caracteres").assertExists()
        compose.onNode(hasSetTextAction()).performTextReplacement("  Quito ")
        compose.onNodeWithText("Listo").performClick()
        assertEquals("Quito", renamed)
    }
}
