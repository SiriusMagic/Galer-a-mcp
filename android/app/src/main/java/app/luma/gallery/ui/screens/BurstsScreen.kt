package app.luma.gallery.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BurstMode
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.luma.gallery.R
import app.luma.gallery.data.Burst
import app.luma.gallery.data.Bursts
import app.luma.gallery.data.Media
import coil.compose.AsyncImage
import com.zirakusa.familia.ui.FamiliaEmptyState
import java.text.DateFormat
import java.util.Date

/** «Ráfagas»: each burst as a strip of its shots; a tap opens it to choose what to keep. */
@Composable fun BurstsScreen(bursts: List<Burst>, onOpen: (String) -> Unit, header: @Composable () -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 120.dp)) {
        item { header() }
        if (bursts.isEmpty()) item {
            FamiliaEmptyState(Icons.Outlined.BurstMode, stringResource(R.string.bursts_empty_title), stringResource(R.string.bursts_empty), Modifier.padding(top = 24.dp))
        }
        items(bursts, key = { it.id }) { b ->
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable { onOpen(b.id) }.padding(14.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    b.items.take(5).forEach { AsyncImage(it.uri, null, Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(10.dp)), contentScale = ContentScale.Crop) }
                    repeat(5 - minOf(5, b.items.size)) { Spacer(Modifier.weight(1f)) }
                }
                Text(pluralStringResource(R.plurals.photos_count, b.items.size, b.items.size) + " · " +
                    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(b.items.first().takenAt)),
                    Modifier.padding(top = 8.dp), fontSize = 15.sp)
            }
        }
    }
}

/**
 * One burst, or one group of «Duplicadas y parecidas»: tick what to keep ([start] starts ticked; in a burst, the middle shot). «Conservar solo estas» sends the rest to the trash
 * (Android asks first); «Conservar todas» takes the burst off the list.
 */
@Composable fun BurstPick(burst: Burst, onTrash: (List<Media>) -> Unit, onKeepAll: () -> Unit, start: Media = burst.cover,
    header: @Composable () -> Unit) {
    var keep by remember(burst.id) { mutableStateOf(setOf(start.key)) }
    Box(Modifier.fillMaxSize()) {
        LazyVerticalGrid(GridCells.Fixed(3), Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 4.dp, end = 4.dp, bottom = 160.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column { header(); Text(stringResource(R.string.burst_pick_hint), Modifier.padding(horizontal = 18.dp, vertical = 4.dp)) }
            }
            items(burst.items, key = { it.key }) { m ->
                val on = m.key in keep
                SelectableTile(true, on, Modifier.fillMaxWidth().aspectRatio(1f).clickable { keep = if (on) keep - m.key else keep + m.key }) {
                    AsyncImage(m.uri, m.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                }
            }
        }
        Column(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Button({ Bursts.toRemove(burst, keep)?.let(onTrash) }, Modifier.fillMaxWidth(), enabled = keep.isNotEmpty() && keep.size < burst.items.size) {
                Text(stringResource(R.string.burst_keep_selected))
            }
            OutlinedButton(onKeepAll, Modifier.fillMaxWidth()) { Text(stringResource(R.string.burst_keep_all)) }
        }
    }
}
