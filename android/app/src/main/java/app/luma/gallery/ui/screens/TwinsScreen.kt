package app.luma.gallery.ui.screens

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.luma.gallery.R
import app.luma.gallery.data.Media
import app.luma.gallery.data.Twin
import app.luma.gallery.data.Twins
import coil.compose.AsyncImage
import com.zirakusa.familia.ui.FamiliaEmptyState
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * «Duplicadas y parecidas»: «Buscar» (with progress, and it can be stopped), then the exact copies, with «Dejar una de cada»,
 * and the look-alikes, which are always chosen by hand. [twins] null: not searched since Luma opened.
 */
@Composable fun TwinsScreen(twins: List<Twin>?, find: suspend ((Int, Int) -> Unit) -> Unit, onTrash: (List<Media>) -> Unit,
    onOpen: (String) -> Unit, header: @Composable () -> Unit) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var progress by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }
    val same = twins.orEmpty().filter { it.same }
    val similar = twins.orEmpty().filterNot { it.same }
    val extras = Twins.leftovers(same)
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 120.dp)) {
        item { header() }
        item {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.twins_hint))
                val p = progress
                if (p != null) {
                    Text(stringResource(R.string.twins_scanning, p.first, p.second))
                    LinearProgressIndicator({ if (p.second == 0) 0f else p.first.toFloat() / p.second }, Modifier.fillMaxWidth())
                    OutlinedButton({ job?.cancel() }) { Text(stringResource(R.string.cancel)) }
                } else Button({ progress = 0 to 0; job = scope.launch { try { find { d, t -> progress = d to t } } finally { progress = null } } }) {
                    Text(stringResource(if (twins == null) R.string.twins_scan else R.string.twins_again))
                }
            }
        }
        if (twins != null && twins.isEmpty() && progress == null) item {
            FamiliaEmptyState(Icons.Outlined.PhotoLibrary, stringResource(R.string.twins_empty_title), stringResource(R.string.twins_empty), Modifier.padding(top = 24.dp))
        }
        if (same.isNotEmpty()) item {
            Column(Modifier.padding(horizontal = 22.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.twins_same), style = MaterialTheme.typography.titleLarge)
                Text(stringResource(R.string.twins_same_hint, Formatter.formatShortFileSize(context, same.sumOf { it.extra })),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = .7f))
                Button({ onTrash(extras) }, enabled = progress == null) { Text(pluralStringResource(R.plurals.twins_clean, extras.size, extras.size)) }
            }
        }
        items(same, key = { it.id }) { TwinCard(it, Formatter.formatShortFileSize(context, it.extra), onOpen) }
        if (similar.isNotEmpty()) item {
            Column(Modifier.padding(horizontal = 22.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.twins_similar), style = MaterialTheme.typography.titleLarge)
                Text(stringResource(R.string.twins_similar_hint), color = MaterialTheme.colorScheme.onSurface.copy(alpha = .7f))
            }
        }
        items(similar, key = { it.id }) { TwinCard(it, Formatter.formatShortFileSize(context, it.extra), onOpen) }
    }
}

@Composable private fun TwinCard(t: Twin, size: String, onOpen: (String) -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp))
        .background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable { onOpen(t.id) }.padding(14.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            t.items.take(4).forEach { AsyncImage(it.uri, null, Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(10.dp)), contentScale = ContentScale.Crop) }
            repeat(4 - minOf(4, t.items.size)) { Spacer(Modifier.weight(1f)) }
        }
        val videos = t.best.isVideo
        Text(pluralStringResource(if (videos) R.plurals.twins_videos else R.plurals.photos_count, t.items.size, t.items.size) + " · " +
            stringResource(R.string.twins_extra, size), Modifier.padding(top = 8.dp), fontSize = 15.sp)
    }
}
