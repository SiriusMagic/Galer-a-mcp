package app.luma.gallery.ui.tools

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.luma.gallery.R
import app.luma.gallery.data.Media
import app.luma.gallery.data.PdfPages
import app.luma.gallery.ui.edit.EditColors
import coil.compose.AsyncImage
import kotlinx.coroutines.launch

/**
 * «Exportar a PDF»: the pages in order (hold ≡ and drag, or ↑ ↓), at most [PdfPages.MAX], then «Crear PDF»
 * (Documents/Luma). Videos are skipped.
 */
@Composable fun PdfScreen(items: List<Media>, save: suspend (List<Media>) -> Boolean, onClose: () -> Unit) {
    var pages by remember(items) { mutableStateOf(PdfPages.pick(items)) }
    val left = remember(items) { PdfPages.leftOut(items) }
    var busy by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf<Int?>(null) }
    var offset by remember { mutableFloatStateOf(0f) }
    var rowPx by remember { mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()
    ToolFrame(stringResource(R.string.export_pdf), onClose, busy) {
        Text(stringResource(R.string.pdf_order_hint), Modifier.padding(horizontal = 20.dp), color = EditColors.Muted)
        if (left > 0) Text(pluralStringResource(R.plurals.pdf_left_out, left, PdfPages.MAX, left), Modifier.padding(horizontal = 20.dp, vertical = 4.dp), color = EditColors.Muted)
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(12.dp)) {
            itemsIndexed(pages, key = { _, m -> m.key }) { i, m ->
                Row(Modifier.fillMaxWidth().onSizeChanged { rowPx = it.height.toFloat() }
                    .graphicsLayer { translationY = if (dragging == i) offset else 0f }.padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("${i + 1}", Modifier.width(32.dp), color = Color.White)
                    AsyncImage(m.uri, m.name, Modifier.size(56.dp).clip(RoundedCornerShape(8.dp)), contentScale = ContentScale.Crop)
                    Text(m.name, Modifier.weight(1f).padding(horizontal = 12.dp), color = Color.White, maxLines = 1)
                    IconButton({ pages = PdfPages.move(pages, i, i - 1) }, enabled = i > 0) { Icon(Icons.Default.KeyboardArrowUp, stringResource(R.string.move_up), tint = Color.White) }
                    IconButton({ pages = PdfPages.move(pages, i, i + 1) }, enabled = i < pages.lastIndex) { Icon(Icons.Default.KeyboardArrowDown, stringResource(R.string.move_down), tint = Color.White) }
                    Icon(Icons.Default.DragHandle, stringResource(R.string.pdf_drag), Modifier.padding(8.dp).pointerInput(m.key) {
                        detectDragGesturesAfterLongPress(onDragStart = { dragging = pages.indexOf(m); offset = 0f },
                            onDragEnd = { dragging?.let { from -> pages = PdfPages.move(pages, from, PdfPages.dropAt(from, offset, rowPx, pages.size)) }; dragging = null; offset = 0f },
                            onDragCancel = { dragging = null; offset = 0f }) { change, amount -> change.consume(); offset += amount.y }
                    }, tint = Color.White)
                }
            }
        }
        ToolButton(stringResource(R.string.pdf_create), enabled = pages.isNotEmpty() && !busy) {
            busy = true
            scope.launch { if (save(pages)) onClose(); busy = false }
        }
    }
}
