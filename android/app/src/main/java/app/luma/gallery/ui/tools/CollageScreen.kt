package app.luma.gallery.ui.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.luma.gallery.R
import app.luma.gallery.data.Media
import app.luma.gallery.edit.CollageLayout
import app.luma.gallery.edit.Collages
import coil.compose.AsyncImage
import kotlinx.coroutines.launch

/** «Collage»: the photos in a layout (preview as it will be saved), white or black background, «Guardar». */
@Composable fun CollageScreen(items: List<Media>, save: suspend (List<Media>, CollageLayout, Int) -> Boolean, onClose: () -> Unit) {
    val photos = items.filterNot { it.isVideo }.take(Collages.MAX)
    val layouts = Collages.layoutsFor(photos.size)
    var layout by remember { mutableStateOf(layouts.firstOrNull()) }
    var black by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    ToolFrame(stringResource(R.string.collage), onClose, busy) {
        val chosen = layout
        Box(Modifier.weight(1f).fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
            if (chosen == null) androidx.compose.material3.Text(stringResource(R.string.collage_need), color = Color.White)
            else {
                val (cw, ch) = Collages.canvas(chosen)
                BoxWithConstraints(Modifier.aspectRatio(cw.toFloat() / ch).background(if (black) Color.Black else Color.White)) {
                    val w = constraints.maxWidth; val h = constraints.maxHeight
                    val density = LocalDensity.current
                    Collages.cells(chosen, w, h, 0.012f * minOf(w, h)).zip(photos).forEach { (cell, m) ->
                        with(density) {
                            AsyncImage(m.uri, null, Modifier.offset(cell[0].toDp(), cell[1].toDp()).size((cell[2] - cell[0]).toDp(), (cell[3] - cell[1]).toDp()),
                                contentScale = ContentScale.Crop)
                        }
                    }
                }
            }
        }
        if (chosen != null && layouts.size > 1) ChoiceRow(layouts, chosen, { (layouts.indexOf(it) + 1).toString() + " · " + it.count }) { layout = it }
        ChoiceRow(listOf(false, true), black, { stringResource(if (it) R.string.collage_black else R.string.collage_white) }) { black = it }
        ToolButton(stringResource(R.string.edit_save), enabled = chosen != null && !busy) {
            val l = chosen ?: return@ToolButton
            busy = true
            scope.launch { if (save(photos, l, if (black) android.graphics.Color.BLACK else android.graphics.Color.WHITE)) onClose(); busy = false }
        }
    }
}
