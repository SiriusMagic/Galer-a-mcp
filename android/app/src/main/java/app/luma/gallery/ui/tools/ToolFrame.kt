package app.luma.gallery.ui.tools

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.luma.gallery.R
import app.luma.gallery.ui.edit.EditColors

/** Full-screen, black, like the editor: back and [title] on top, then [content]. Used by Collage, Escanear, Vídeo. */
@Composable fun ToolFrame(title: String, onClose: () -> Unit, busy: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        BackHandler(onBack = onClose)
        Column(Modifier.fillMaxSize().background(EditColors.Back).systemBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), tint = Color.White) }
                Text(title, Modifier.padding(start = 8.dp).weight(1f), color = Color.White, fontSize = 22.sp)
                if (busy) CircularProgressIndicator(Modifier.size(28.dp).padding(end = 8.dp), color = EditColors.Active)
            }
            content()
        }
    }
}

/** A row of choices (the chosen one white). */
@Composable fun <T> ChoiceRow(items: List<T>, chosen: T, name: @Composable (T) -> String, onPick: (T) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach { item ->
            val on = item == chosen
            Text(name(item), Modifier.clip(CircleShape).background(if (on) Color.White else EditColors.Button).clickable { onPick(item) }
                .padding(horizontal = 16.dp, vertical = 9.dp), color = if (on) Color.Black else Color.White, fontSize = 14.sp)
        }
    }
}

/** The main button at the bottom of a tool. */
@Composable fun ToolButton(label: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Button(onClick, modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth(), enabled = enabled,
        colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black)) { Text(label) }
}
