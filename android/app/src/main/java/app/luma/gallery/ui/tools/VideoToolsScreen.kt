package app.luma.gallery.ui.tools

import androidx.compose.foundation.layout.*
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.luma.gallery.R
import app.luma.gallery.data.Library
import app.luma.gallery.data.Media
import app.luma.gallery.data.TrimRules
import app.luma.gallery.edit.Gif
import app.luma.gallery.ui.edit.EditColors
import app.luma.gallery.ui.screens.VideoPlayer
import kotlinx.coroutines.launch

/**
 * «Recortar vídeo o GIF»: the video, the start and end to keep, «Guardar recorte» (a new MP4, the original stays)
 * and «Exportar GIF» (the first 5 s of the part chosen). «Abrir en otra app» for anything else.
 */
@Composable fun VideoToolsScreen(item: Media, trim: suspend (Media, Long, Long) -> Boolean, gif: suspend (Media, Long, Long) -> Boolean,
    openElsewhere: () -> Unit, onClose: () -> Unit) {
    val duration = item.durationMs.coerceAtLeast(1)
    var range by remember { mutableStateOf(0f..duration.toFloat()) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val (start, end) = TrimRules.clamp(range.start.toLong(), range.endInclusive.toLong(), duration)
    fun run(job: suspend (Media, Long, Long) -> Boolean, s: Long, e: Long) {
        busy = true
        scope.launch { if (job(item, s, e)) onClose(); busy = false }
    }
    ToolFrame(stringResource(R.string.video_tools), onClose, busy) {
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { VideoPlayer(item.uri, Modifier.fillMaxSize()) }
        Text(stringResource(R.string.video_trim_hint), Modifier.padding(horizontal = 24.dp, vertical = 6.dp), color = EditColors.Muted)
        Text(Library.duration(start) + " – " + Library.duration(end), Modifier.fillMaxWidth(), color = Color.White, textAlign = TextAlign.Center)
        RangeSlider(range, { range = it }, Modifier.padding(horizontal = 24.dp), valueRange = 0f..duration.toFloat(),
            colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = EditColors.Active, inactiveTrackColor = EditColors.Button))
        ToolButton(stringResource(R.string.video_trim_save), enabled = !busy && !TrimRules.whole(start, end, duration)) { run(trim, start, end) }
        ToolButton(stringResource(R.string.video_gif), enabled = !busy) { run(gif, start, minOf(end, start + Gif.MAX_MS)) }
        TextButton(openElsewhere, Modifier.align(Alignment.CenterHorizontally)) { Text(stringResource(R.string.video_open_other), color = Color.White) }
    }
}
