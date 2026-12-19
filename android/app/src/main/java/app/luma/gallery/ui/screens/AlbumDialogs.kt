package app.luma.gallery.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.luma.gallery.R
import app.luma.gallery.data.Album
import app.luma.gallery.data.AlbumKind
import app.luma.gallery.data.AlbumPrefs
import app.luma.gallery.data.AlbumRules
import app.luma.gallery.data.AlbumSort
import app.luma.gallery.data.NameProblem

/** What the album menu can do; folder-only actions are null for built-in albums. */
class AlbumMenuActions(val resetCover: (() -> Unit)?, val rename: (() -> Unit)?, val others: (() -> Unit)?, val inOthers: Boolean,
    val merge: (() -> Unit)?, val delete: (() -> Unit)?, val slideshow: () -> Unit)

/** Long press on an album: portada automática, renombrar, Otros, fusionar, eliminar, presentación. */
@Composable fun AlbumMenu(album: Album, actions: AlbumMenuActions, onDismiss: () -> Unit) {
    AlertDialog(onDismiss, confirmButton = { TextButton(onDismiss) { Text(stringResource(R.string.close)) } },
        title = { Text(albumName(album)) },
        text = {
            Column {
                @Composable fun row(label: String, run: (() -> Unit)?) {
                    if (run != null) Text(label, Modifier.fillMaxWidth().clickable { onDismiss(); run() }.padding(vertical = 14.dp))
                }
                row(stringResource(R.string.slideshow), actions.slideshow)
                row(stringResource(R.string.album_cover_reset), actions.resetCover)
                row(stringResource(R.string.album_rename), actions.rename)
                row(stringResource(if (actions.inOthers) R.string.album_from_others else R.string.album_to_others), actions.others)
                row(stringResource(R.string.album_merge), actions.merge)
                row(stringResource(R.string.album_delete), actions.delete)
            }
        })
}

/** «Renombrar»: the new name, checked as it is typed (empty, too long, bad characters, already used). */
@Composable fun RenameDialog(album: Album, existing: List<String>, onDismiss: () -> Unit, onRename: (String) -> Unit) {
    var name by remember { mutableStateOf(album.name) }
    val problem = AlbumRules.check(name, existing, current = album.name)
    AlertDialog(onDismiss, title = { Text(stringResource(R.string.album_rename)) },
        text = {
            Column {
                Text(stringResource(R.string.album_rename_text))
                OutlinedTextField(name, { name = it }, Modifier.padding(top = 12.dp).fillMaxWidth(), singleLine = true, isError = problem != null,
                    supportingText = problem?.let { { Text(nameProblem(it)) } })
            }
        },
        confirmButton = { TextButton({ onRename(name.trim()) }, enabled = problem == null && name.trim() != album.name) { Text(stringResource(R.string.done)) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } })
}

@Composable fun nameProblem(p: NameProblem) = when (p) {
    NameProblem.EMPTY -> stringResource(R.string.name_empty)
    NameProblem.TOO_LONG -> pluralStringResource(R.plurals.name_too_long, AlbumRules.MAX_NAME, AlbumRules.MAX_NAME)
    NameProblem.BAD_CHARACTERS -> stringResource(R.string.album_name_bad)
    NameProblem.DUPLICATE -> stringResource(R.string.name_duplicate)
}

/** «Fusionar con…»: every item of [album] moves into the album picked here. */
@Composable fun MergeDialog(album: Album, targets: List<Album>, onDismiss: () -> Unit, onMerge: (Album) -> Unit) {
    AlertDialog(onDismiss, title = { Text(stringResource(R.string.album_merge)) },
        text = {
            Column {
                Text(stringResource(R.string.album_merge_text, album.name))
                LazyColumn(Modifier.heightIn(max = 320.dp).padding(top = 8.dp)) {
                    items(targets.filter { it.kind == AlbumKind.FOLDER && it.id != album.id }, key = { it.id }) { t ->
                        Text(t.name, Modifier.fillMaxWidth().clickable { onMerge(t) }.padding(vertical = 12.dp))
                    }
                }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } })
}

/**
 * «Eliminar álbum»: «Quitar solo el álbum» keeps the photos in Fotos (out of any album), or «Eliminar también las
 * fotos» sends them to the trash ([onDelete] is null before Android 11). Android asks again either way.
 */
@Composable fun DeleteAlbumDialog(album: Album, onDismiss: () -> Unit, onKeepPhotos: () -> Unit, onDelete: (() -> Unit)?) {
    AlertDialog(onDismiss, title = { Text(stringResource(R.string.album_delete)) },
        text = {
            Column {
                Text(pluralStringResource(R.plurals.album_delete_text, album.count, album.count))
                TextButton(onKeepPhotos, Modifier.fillMaxWidth()) { Text(stringResource(R.string.album_delete_keep)) }
                onDelete?.let { TextButton(it, Modifier.fillMaxWidth()) { Text(stringResource(R.string.album_delete_all), color = MaterialTheme.colorScheme.error) } }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } })
}

/** «Ordenar álbumes»: by count, name, newest, oldest or by hand (↑ ↓). */
@Composable fun SortDialog(prefs: AlbumPrefs, shown: List<Album>, onChange: (AlbumPrefs) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(onDismiss, title = { Text(stringResource(R.string.sort_albums)) },
        confirmButton = { TextButton(onDismiss) { Text(stringResource(R.string.done)) } },
        text = {
            LazyColumn(Modifier.heightIn(max = 460.dp)) {
                items(AlbumSort.entries) { sort ->
                    Row(Modifier.fillMaxWidth().clickable { onChange(prefs.copy(sort = sort, order = if (sort == AlbumSort.CUSTOM && prefs.order.isEmpty()) shown.map { it.id } else prefs.order)) },
                        verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(prefs.sort == sort, null)
                        Text(stringResource(sortName(sort)), Modifier.padding(start = 8.dp))
                    }
                }
                if (prefs.sort == AlbumSort.CUSTOM) items(shown, key = { "o-" + it.id }) { a ->
                    val ids = shown.map { it.id }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(a.name, Modifier.weight(1f).padding(start = 12.dp), maxLines = 1)
                        IconButton({ onChange(prefs.copy(order = AlbumRules.move(ids, a.id, -1))) }) { Icon(Icons.Default.KeyboardArrowUp, stringResource(R.string.move_up)) }
                        IconButton({ onChange(prefs.copy(order = AlbumRules.move(ids, a.id, 1))) }) { Icon(Icons.Default.KeyboardArrowDown, stringResource(R.string.move_down)) }
                    }
                }
            }
        })
}

private fun sortName(s: AlbumSort) = when (s) {
    AlbumSort.COUNT -> R.string.sort_count; AlbumSort.NAME -> R.string.sort_name; AlbumSort.NEWEST -> R.string.sort_newest
    AlbumSort.OLDEST -> R.string.sort_oldest; AlbumSort.CUSTOM -> R.string.sort_custom
}
