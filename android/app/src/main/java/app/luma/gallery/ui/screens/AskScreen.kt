package app.luma.gallery.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import app.luma.gallery.R
import app.luma.gallery.data.AlbumPrefs
import app.luma.gallery.data.AlbumSort
import app.luma.gallery.data.Media
import app.luma.gallery.data.Veil
import app.luma.gallery.mcp.AskNotes
import app.luma.gallery.mcp.Change
import app.luma.gallery.mcp.Plan
import app.luma.gallery.ui.GalleryState
import coil.compose.AsyncImage
import com.zirakusa.familia.ui.GuardTouches
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** What the AI asked, whole: every photo it touches and what would happen to it. Only a tap here does it. */
@Composable fun AskDialog(state: GalleryState) {
    val context = LocalContext.current
    val asks = state.asks
    LaunchedEffect(state.working) { asks.resume() }
    asks.notice?.let { id -> LaunchedEffect(id) { Toast.makeText(context, id, Toast.LENGTH_LONG).show(); asks.notice = null } }
    val asked = asks.shown ?: return
    val colors = MaterialTheme.colorScheme
    Dialog(asks::close) {
        GuardTouches()
        Column(Modifier.clip(RoundedCornerShape(28.dp)).background(colors.surfaceContainerHigh).padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(stringResource(AskNotes.title(asked.confirm)), fontSize = 20.sp, color = colors.onSurface)
            LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(8.dp)) { parts(asked.plan, state) }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TextButton({ asks.launch { asks.decide(false) } }, Modifier.weight(1f)) { Text(stringResource(R.string.ask_no), color = colors.onSurface) }
                TextButton({ asks.launch { asks.decide(true) } }, Modifier.weight(1f).clip(CircleShape).background(colors.primary)) {
                    Text(stringResource(R.string.ask_yes), color = colors.onPrimary)
                }
            }
        }
    }
}

private fun LazyListScope.parts(p: Plan, state: GalleryState) {
    val change = p.change
    when (change) {
        is Change.Favorite -> line { stringResource(if (change.on) R.string.ask_favorite_on else R.string.ask_favorite_off) }
        is Change.Copy -> line { stringResource(R.string.ask_copy_to, Veil.plain(change.album)) }
        is Change.Move -> {
            change.from?.let { from -> line { stringResource(R.string.ask_from, Veil.plain(from)) } }
            line { change.album?.let { stringResource(R.string.ask_move_to, Veil.plain(it)) } ?: stringResource(R.string.ask_move_out) }
            line(small = true) { stringResource(R.string.ask_android) }
        }
        Change.Restore -> { line { stringResource(R.string.ask_restore_text) }; line(small = true) { stringResource(R.string.ask_android) } }
        is Change.Albums -> albums(p, change, state)
    }
    if (p.items.isEmpty()) return
    if (change is Change.Restore) label { stringResource(R.string.ask_now) }
    else if (p.tool == "gallery_album_cover") label { stringResource(R.string.ask_then) }
    else label { stringResource(R.string.ask_items, p.items.size) }
    items(p.items, key = { it.key }) { Photo(it) }
    if (change is Change.Restore) state.asks.original(p.items.first())?.let { file ->
        label { stringResource(R.string.ask_then) }
        item { Thumb(file) }
    }
}

private fun LazyListScope.albums(p: Plan, change: Change.Albums, state: GalleryState) {
    val before = change.before; val after = change.after
    when (p.tool) {
        "gallery_album_cover" -> {
            line { stringResource(R.string.ask_album, subject(p.album.orEmpty(), state)) }
            p.cover?.let { c -> label { stringResource(R.string.ask_now) }; item { Photo(c) } }
            if (p.items.isEmpty()) { label { stringResource(R.string.ask_then) }; line { stringResource(R.string.ask_cover_auto) } }
        }
        "gallery_album_set_visible" -> {
            line { stringResource(R.string.ask_album, Veil.plain(p.album.orEmpty())) }
            line { stringResource(if (p.album in after.others) R.string.ask_to_others else R.string.ask_from_others) }
        }
        "gallery_memory_remove" -> {
            p.memory?.let { m -> line { title(m) } }
            line { stringResource(if (after.memoryOut.size < before.memoryOut.size) R.string.ask_memory_back else R.string.ask_memory_out) }
        }
        else -> {
            label { stringResource(R.string.ask_now) }; order(before)
            label { stringResource(R.string.ask_then) }; order(after)
        }
    }
}

private fun LazyListScope.order(prefs: AlbumPrefs) {
    line { stringResource(when (prefs.sort) {
        AlbumSort.COUNT -> R.string.sort_count; AlbumSort.NAME -> R.string.sort_name; AlbumSort.NEWEST -> R.string.sort_newest
        AlbumSort.OLDEST -> R.string.sort_oldest; AlbumSort.CUSTOM -> R.string.sort_custom
    }) }
    if (prefs.sort == AlbumSort.CUSTOM) prefs.order.forEachIndexed { i, album -> line(small = true) { "${i + 1}. " + Veil.plain(album) } }
}

/** An album by its name on screen («@camera» is Cámara), or the year of «year:2024». */
@Composable private fun subject(id: String, state: GalleryState): String =
    state.albums.first.firstOrNull { it.id == id }?.let { albumName(it) } ?: Veil.plain(id.removePrefix("year:"))

private fun LazyListScope.line(small: Boolean = false, text: @Composable () -> String) = item {
    Text(text(), color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (small) .7f else 1f), fontSize = if (small) 14.sp else 16.sp)
}
private fun LazyListScope.label(text: @Composable () -> String) = item {
    Text(text(), Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.primary, fontSize = 13.sp)
}

/** One photo or video: how it looks, its name, its album and its day. */
@Composable private fun Photo(m: Media) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    Thumb(m.uri)
    Column(Modifier.weight(1f)) {
        Text(Veil.plain(m.name), color = MaterialTheme.colorScheme.onSurface, fontSize = 15.sp)
        val day = Instant.ofEpochMilli(m.takenAt).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
        Text(Veil.plain(m.folder) + " · " + day + if (m.isVideo) " · " + stringResource(R.string.ask_video) else "",
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = .7f), fontSize = 13.sp)
    }
}

@Composable private fun Thumb(model: Any) = AsyncImage(model, null, Modifier.size(64.dp).clip(RoundedCornerShape(10.dp))
    .background(MaterialTheme.colorScheme.surfaceVariant), contentScale = ContentScale.Crop)
