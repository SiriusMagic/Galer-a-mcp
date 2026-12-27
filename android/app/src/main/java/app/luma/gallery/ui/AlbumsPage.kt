package app.luma.gallery.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.ui.res.stringResource
import app.luma.gallery.R
import app.luma.gallery.data.Album
import app.luma.gallery.data.AlbumKind
import app.luma.gallery.data.AlbumRules
import app.luma.gallery.data.Library
import app.luma.gallery.ui.screens.*

/**
 * Álbumes (and «Otros álbumes»): the albums in the chosen order, the card with Ráfagas, Duplicadas y parecidas, Lugares, Otros, Bóveda and
 * the trash, and what a long press on an album offers (presentación, portada automática, renombrar, Otros, fusionar,
 * eliminar). Moving or deleting files always goes through Android's confirmation ([GalleryActions]).
 */
@Composable fun AlbumsPage(state: GalleryState, actions: GalleryActions, onNewAlbum: () -> Unit) {
    var menu by remember { mutableStateOf<Album?>(null) }
    var renaming by remember { mutableStateOf<Album?>(null) }
    var merging by remember { mutableStateOf<Album?>(null) }
    var deleting by remember { mutableStateOf<Album?>(null) }
    var sorting by remember { mutableStateOf(false) }
    val (pinned, main, others) = state.arranged
    val inOthers = state.page == Page.OTHERS
    fun items(a: Album) = Library.filter(state.media, state.favorites, a.id)
    val links = if (inOthers) emptyList() else listOfNotNull(
        AlbumLink(Icons.Default.BurstMode, stringResource(R.string.bursts), state.bursts.size) { state.go(Page.BURSTS) },
        // Deleting needs Android's trash (Android 11).
        actions.trash?.let { AlbumLink(Icons.Default.FilterNone, stringResource(R.string.twins), state.twins?.size?.takeIf { n -> n > 0 }) { state.go(Page.TWINS) } },
        AlbumLink(Icons.Default.Place, stringResource(R.string.places), null) { state.go(Page.PLACES) },
        others.takeIf { it.isNotEmpty() }?.let { AlbumLink(Icons.Default.FolderOpen, stringResource(R.string.others_albums), it.size) { state.go(Page.OTHERS) } },
        AlbumLink(Icons.Default.Lock, stringResource(R.string.vault), null, actions.openVault),
        actions.trash?.let { AlbumLink(Icons.Default.Delete, stringResource(R.string.trash), state.trash.size) { state.go(Page.TRASH) } })
    AlbumsScreen(if (inOthers) emptyList() else pinned, if (inOthers) others else main, links, state::openAlbum, { menu = it },
        moreTitle = if (inOthers) stringResource(R.string.others_hint) else null) {
        Header(stringResource(if (inOthers) R.string.others_albums else R.string.albums), if (inOthers) ({ state.back() }) else null) {
            if (!inOthers) {
                Action(Icons.Default.Add, R.string.new_album, onNewAlbum)
                Action(Icons.AutoMirrored.Filled.Sort, R.string.sort_albums) { sorting = true }
            }
            Action(Icons.Default.Settings, R.string.settings) { state.go(Page.SETTINGS) }
        }
    }
    menu?.let { a ->
        val folder = a.kind == AlbumKind.FOLDER
        AlbumMenu(a, AlbumMenuActions(
            resetCover = if (a.id in state.albumPrefs.covers) ({ state.updateAlbums { it.copy(covers = it.covers - a.id) } }) else null,
            rename = if (folder) ({ renaming = a }) else null,
            others = if (folder) ({ state.updateAlbums { AlbumRules.setOthers(it, a.id, a.id !in it.others) } }) else null,
            inOthers = a.id in state.albumPrefs.others,
            merge = if (folder && main.size + others.size > 1) ({ merging = a }) else null,
            delete = if (folder) ({ deleting = a }) else null,
            slideshow = { state.slideshow = items(a) }), onDismiss = { menu = null })
    }
    renaming?.let { a ->
        RenameDialog(a, (main + others).map { it.name }, { renaming = null }) { name -> renaming = null; actions.moveAlbum(a.id, items(a), name) }
    }
    merging?.let { a -> MergeDialog(a, main + others, { merging = null }) { t -> merging = null; actions.moveAlbum(a.id, AlbumRules.mergePlan(state.media, listOf(a.id), t.id), t.name) } }
    deleting?.let { a ->
        DeleteAlbumDialog(a, { deleting = null }, onKeepPhotos = { deleting = null; actions.moveAlbum(a.id, items(a), null) },
            onDelete = actions.trash?.let { trash -> { deleting = null; trash(items(a)) } })
    }
    if (sorting) SortDialog(state.albumPrefs, main, { p -> state.updateAlbums { p } }) { sorting = false }
}
