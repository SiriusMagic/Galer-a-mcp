package app.luma.gallery.ui.tools

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.luma.gallery.R
import app.luma.gallery.data.Media
import app.luma.gallery.edit.Pt
import app.luma.gallery.edit.Render
import app.luma.gallery.edit.ScanMode
import app.luma.gallery.ui.edit.EditColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * «Escanear documento»: page by page, the corners found on the photo (drag them to the sheet's edges), the look
 * (Color, Documento without shadows, B/N) and «Guardar imágenes» (Escaneos) or «Guardar PDF» (Documents/Luma).
 */
@Composable fun ScanScreen(items: List<Media>, preview: suspend (Media, Int) -> Bitmap?,
    save: suspend (List<Media>, List<List<Pt>>, ScanMode, Boolean) -> Boolean, onClose: () -> Unit) {
    val pages = items.filterNot { it.isVideo }
    var index by remember { mutableIntStateOf(0) }
    val corners = remember { mutableStateMapOf<Int, List<Pt>>() }
    var mode by remember { mutableStateOf(ScanMode.DOCUMENT) }
    var busy by remember { mutableStateOf(false) }
    var picture by remember { mutableStateOf<Bitmap?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(index) {
        picture = null
        val p = preview(pages[index], 1200) ?: return@LaunchedEffect
        picture = p
        if (index !in corners) corners[index] = withContext(Dispatchers.Default) { Render.guessCorners(p) }
    }
    fun finish(pdf: Boolean) {
        busy = true
        scope.launch { if (save(pages, pages.indices.map { corners[it].orEmpty() }, mode, pdf)) onClose(); busy = false }
    }
    ToolFrame(stringResource(R.string.scan_document) + if (pages.size > 1) " · " + stringResource(R.string.scan_page, index + 1, pages.size) else "", onClose, busy) {
        Text(stringResource(R.string.scan_hint), Modifier.padding(horizontal = 24.dp), color = EditColors.Muted)
        Box(Modifier.weight(1f).fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
            picture?.let { p -> Corners(p, corners[index].orEmpty()) { corners[index] = it } }
        }
        ChoiceRow(ScanMode.entries, mode, { stringResource(when (it) { ScanMode.COLOR -> R.string.scan_color; ScanMode.DOCUMENT -> R.string.scan_doc; ScanMode.BLACK_WHITE -> R.string.scan_bw }) }) { mode = it }
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton({ index-- }, enabled = index > 0) { Text(stringResource(R.string.scan_back), color = Color.White) }
            TextButton({ picture?.let { p -> corners[index] = Render.guessCorners(p) } }) { Text(stringResource(R.string.scan_redetect), color = Color.White) }
            TextButton({ index++ }, enabled = index < pages.lastIndex) { Text(stringResource(R.string.scan_next), color = Color.White) }
        }
        Row {
            ToolButton(stringResource(R.string.scan_save_images), Modifier.weight(1f), !busy && pages.isNotEmpty()) { finish(false) }
            ToolButton(stringResource(R.string.scan_save_pdf), Modifier.weight(1f), !busy && pages.isNotEmpty()) { finish(true) }
        }
    }
}

/** The photo with the four corners joined; the nearest corner follows the finger. */
@Composable private fun Corners(picture: Bitmap, corners: List<Pt>, onChange: (List<Pt>) -> Unit) {
    val image = remember(picture) { picture.asImageBitmap() }
    val latest by rememberUpdatedState(corners)
    Box(Modifier.aspectRatio(picture.width.toFloat() / picture.height)) {
        Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
        Canvas(Modifier.fillMaxSize().pointerInput(Unit) {
            var grabbed = -1
            detectDragGestures(onDragStart = { at ->
                grabbed = latest.indices.minByOrNull { val c = latest[it]; (c.x * size.width - at.x).let { d -> d * d } + (c.y * size.height - at.y).let { d -> d * d } } ?: -1
            }, onDragEnd = { grabbed = -1 }) { change, _ ->
                if (grabbed >= 0) onChange(latest.toMutableList().also {
                    it[grabbed] = Pt((change.position.x / size.width).coerceIn(0f, 1f), (change.position.y / size.height).coerceIn(0f, 1f))
                })
            }
        }) {
            if (corners.size != 4) return@Canvas
            val pts = corners.map { Offset(it.x * size.width, it.y * size.height) }
            drawPath(Path().apply { moveTo(pts[0].x, pts[0].y); pts.drop(1).forEach { lineTo(it.x, it.y) }; close() }, EditColors.Active, style = Stroke(3.dp.toPx()))
            pts.forEach { drawCircle(Color.White, 11.dp.toPx(), it); drawCircle(EditColors.Active, 7.dp.toPx(), it) }
        }
    }
}
