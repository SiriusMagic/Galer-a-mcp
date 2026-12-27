package app.luma.gallery.ui

import app.luma.gallery.ui.screens.*
import androidx.compose.runtime.*
import androidx.compose.material.icons.filled.*
import androidx.compose.foundation.layout.*
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.luma.gallery.R
import app.luma.gallery.data.AlbumKind
import app.luma.gallery.data.Media
import kotlinx.coroutines.launch
import com.zirakusa.familia.ui.FamiliaErrorState
import com.zirakusa.familia.ui.FamiliaSkeletonGrid

/** Fotos · Álbumes · Memorias · Buscar, Eliminado recientemente, Bóveda, Ajustes, and the viewer on top. */
@Composable fun LumaApp(state: GalleryState, hasPermission: Boolean, onGrant: () -> Unit, actions: GalleryActions,
    settingsLook: @Composable ColumnScope.() -> Unit = {}) {
    BackHandler(state.viewing != null || state.selected.isNotEmpty() || state.album != null || state.page != Page.PHOTOS ||
        state.target != null) { state.back() }
    /** Photos waiting for «Mover / Copiar a…» (null: no dialog), and whether «+» only asks a name. */
    var toAlbum by remember { mutableStateOf<List<Media>?>(null) }
    var naming by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val select: @Composable RowScope.() -> Unit = { Action(Icons.Default.LibraryAddCheck, R.string.select) { state.selectAll() } }
    val settings: @Composable RowScope.() -> Unit = { Action(Icons.Default.Settings, R.string.settings) { state.go(Page.SETTINGS) } }
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        when {
            !hasPermission -> PermissionScreen(onGrant)
            // Reading MediaStore the first time: the shape of the grid that is coming, not a lone «Cargando…».
            !state.loaded -> FamiliaSkeletonGrid(Modifier.statusBarsPadding().padding(top = 72.dp), columns = 4, rows = 7, gap = 2.dp)
            state.page == Page.SETTINGS -> SettingsScreen(actions.openArka, look = settingsLook, saveMode = actions.saveMode(), onSaveMode = actions.setSaveMode,
                widgetOn = actions.widgetOn(), onWidget = actions.setWidgetOn, openHub = state.openHub, onHubOpened = { state.openHub = false }) {
                Header(stringResource(R.string.settings), { state.back() }) {}
            }
            state.page == Page.ALBUMS || state.page == Page.OTHERS -> AlbumsPage(state, actions) { naming = true; toAlbum = emptyList() }
            state.page == Page.BURSTS -> state.bursts.firstOrNull { it.id == state.burst }?.let { b ->
                BurstPick(b, { actions.trash?.invoke(it); state.openBurst(null) }, { state.keepBurst(b.id) }) {
                    Header(stringResource(R.string.bursts), { state.back() }) {}
                }
            } ?: BurstsScreen(state.bursts, { state.openBurst(it) }) { Header(stringResource(R.string.bursts), { state.back() }) { settings() } }
            state.page == Page.TWINS -> state.twins?.firstOrNull { it.id == state.twin }?.let { t ->
                BurstPick(t.asBurst(), { actions.trash?.invoke(it); state.openTwin(null) }, { state.keepTwin(t.id) }, t.best) {
                    Header(stringResource(if (t.same) R.string.twins_same else R.string.twins_similar), { state.back() }) {}
                }
            } ?: TwinsScreen(state.twins, { progress -> state.showTwins(actions.findTwins(progress)) }, { actions.trash?.invoke(it) }, { state.openTwin(it) }) {
                Header(stringResource(R.string.twins), { state.back() }) { settings() }
            }
            state.page == Page.PLACES && state.place == null -> PlacesScreen(state.placeList, state.places.size, actions.hasLocation(),
                actions.askLocation, { progress -> state.places = actions.findPlaces(progress) }, { state.openPlace(it) }) {
                Header(stringResource(R.string.places), { state.back() }) { settings() }
            }
            state.page == Page.PHOTOS && state.album == null && state.target == null && state.zoom == app.luma.gallery.data.Zoom.COVERS ->
                YearsScreen(state.years, { state.zoom = app.luma.gallery.data.Zoom.YEAR }, { state.zoom = app.luma.gallery.data.Zoom.YEAR }, state::slideYearCover) {
                    Header(stringResource(R.string.years), null) { select(); settings() }
                }
            state.page == Page.MEMORIES && state.memory == null -> MemoriesScreen(state.memories, { state.openMemory(it) }) {
                Header(stringResource(R.string.memories), null) { settings() }
            }
            state.page == Page.VAULT && state.vaultStep != null -> state.vaultStep?.let { step ->
                VaultCodeScreen(step, { if (state.vaultOpen) state.showVaultStep(null) else actions.codeWritten() }, actions.rescueVault) {
                    Header(stringResource(R.string.vault), { state.back() }) {}
                }
            }
            state.page == Page.VAULT && state.vaultOpen -> VaultScreen(state.hidden, state.vaultPicked, state::pickHidden, actions.hiddenPicture, actions.showCode) {
                Header(stringResource(R.string.vault), { state.back() }) {}
            }
            else -> Grid(state, actions, select, settings)
        }
        if (hasPermission && state.page != Page.SETTINGS && state.vaultStep == null) Bars(state, actions) { toAlbum = it; naming = false }
    }
    toAlbum?.let { items ->
        val folders = state.albums.second.map { it.name }
        AlbumPicker(folders, naming, onDismiss = { toAlbum = null },
            onMove = { name -> toAlbum = null; if (naming) state.startNewAlbum(name) else { actions.move(items, name); state.clearSelection() } },
            onCopy = { name -> toAlbum = null; actions.copy(items, name); state.clearSelection() })
    }
    state.viewing?.let { item ->
        Viewer(state.visible.ifEmpty { listOf(item) }, item, state.favorites,
            ViewerActions(state::toggleFavorite, { actions.share(listOf(it)) }, { if (it.isVideo) state.trimming = it else state.editing = it }, actions.trash?.let { t -> { m -> t(listOf(m)) } },
                actions.wallpaper, actions.copyClipboard, actions.openWith, toAlbum = { toAlbum = listOf(it); naming = false },
                hide = { actions.hide(listOf(it)) }, pdf = { state.pdfPages = listOf(it) }, exif = actions.exif,
                albumCover = state.album?.takeIf { state.page == Page.PHOTOS }?.let { id -> { m -> state.updateAlbums { it.copy(covers = it.covers + (id to m.key)) } } },
                yearCover = { m -> val y = java.time.Instant.ofEpochMilli(m.takenAt).atZone(java.time.ZoneId.systemDefault()).year
                    state.updateAlbums { it.copy(covers = it.covers + ("year:$y" to m.key)) } },
                scan = { state.scanning = listOf(it) }, motion = actions.motionVideo, motionOff = actions.motionOff,
                qr = { m -> scope.launch { state.qr = actions.readQr(m).orEmpty() } },
                slideshow = { m -> val all = state.visible; val i = all.indexOf(m).coerceAtLeast(0); state.slideshow = all.drop(i) + all.take(i) },
                hasOriginal = actions.hasOriginal, restoreOriginal = actions.restoreOriginal),
            onShowing = { state.viewing = it }, onClose = { state.viewing = null })
    }
    state.editing?.let { item -> Editor(item, actions) { state.editing = null } }
    state.qr?.let { text -> QrDialog(text, { actions.openUri(it); state.qr = null }, { actions.copyText(it); state.qr = null }) { state.qr = null } }
    Overlays(state, actions)
    app.luma.gallery.ui.screens.AskDialog(state)
}

/**
 * «Editar» over everything (the viewer stays below); a saved copy closes it. When the photo can't be opened it says so,
 * with «Volver» and «Reintentar», instead of closing without a word.
 */
@Composable private fun Editor(item: Media, actions: GalleryActions, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    val editor = remember(item.key) { app.luma.gallery.ui.edit.EditorState(scope) }
    var failed by remember(item.key) { mutableStateOf(false) }
    var attempt by remember(item.key) { mutableIntStateOf(0) }
    LaunchedEffect(item.key, attempt) { failed = false; actions.loadEdit(item)?.let { editor.start(it, item.takenAt) } ?: run { failed = true } }
    LaunchedEffect(item.key) { editor.place = actions.placeOf(item) }
    var mode by remember { mutableStateOf(actions.saveMode()) }
    var motion by remember(item.key) { mutableStateOf(false) }
    LaunchedEffect(item.key) { motion = actions.isMotion(item) }
    androidx.compose.ui.window.Dialog(onClose, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        if (failed) Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).systemBarsPadding()) {
            BackHandler(onBack = onClose)
            FamiliaErrorState(onClose, title = stringResource(R.string.edit_load_failed),
                message = stringResource(R.string.edit_load_failed_text), onRetry = { attempt++ })
        } else app.luma.gallery.ui.edit.EditorScreen(editor, onClose, mode, { mode = it; actions.setSaveMode(it) }, motion) { p, m -> actions.saveEdit(item, p, m) }
    }
}

/** The floating bar, or the selection bar with what can be done to the picked items (or the vault's). */
@Composable private fun BoxScope.Bars(state: GalleryState, actions: GalleryActions, onToAlbum: (List<Media>) -> Unit) {
    val picked = state.selection
    val target = state.target
    when {
        state.page == Page.VAULT && state.vaultPicked.isNotEmpty() -> SelectionBar(state.vaultPicked.size, listOf(
            Triple(Icons.Default.Visibility, R.string.unhide) { actions.unhide(state.hiddenPicked); state.clearHiddenPick() },
            Triple(Icons.Default.DeleteForever, R.string.delete_forever) { actions.eraseHidden(state.hiddenPicked); state.clearHiddenPick() },
            Triple(Icons.Default.Close, R.string.cancel) { state.clearHiddenPick() }))
        target != null -> SelectionBar(picked.size, listOf(
            Triple(Icons.Default.DriveFileMove, R.string.move) { actions.move(picked, target); state.finishNewAlbum() },
            Triple(Icons.Default.ContentCopy, R.string.copy) { actions.copy(picked, target); state.finishNewAlbum() },
            Triple(Icons.Default.Close, R.string.cancel) { state.finishNewAlbum() }))
        // An open burst (or group of copies) has its own buttons at the bottom (Conservar…): no floating bar over them.
        picked.isEmpty() -> if (state.burst == null && state.twin == null) FloatingNav(state.page) { state.go(it) }
        state.page == Page.TRASH -> SelectionBar(picked.size, listOf(
            Triple(Icons.AutoMirrored.Filled.Undo, R.string.restore) { actions.restore(picked); state.clearSelection() },
            Triple(Icons.Default.DeleteForever, R.string.delete_forever) { actions.deleteForever(picked); state.clearSelection() },
            Triple(Icons.Default.Close, R.string.cancel) { state.clearSelection() }))
        else -> SelectionBar(picked.size, listOfNotNull(
            Triple(Icons.Default.Share, R.string.share) { actions.share(picked) },
            Triple(Icons.Default.Favorite, R.string.favorite) { state.favoriteSelection() },
            Triple(Icons.Default.PhotoAlbum, R.string.to_album) { onToAlbum(picked) },
            actions.trash?.let { trash -> Triple(Icons.Default.Delete, R.string.delete) { trash(picked); state.clearSelection() } },
            Triple(Icons.Default.Close, R.string.cancel) { state.clearSelection() }),
            more = listOfNotNull(R.string.hide to { actions.hide(picked); state.clearSelection() },
                (R.string.memory_remove to { state.removeFromMemory() }).takeIf { state.page == Page.MEMORIES && state.memory != null },
                R.string.export_pdf to { state.pdfPages = picked.filterNot { it.isVideo }; state.clearSelection() },
                R.string.collage to { state.collage = picked.filterNot { it.isVideo }; state.clearSelection() },
                R.string.slideshow to { state.slideshow = picked; state.clearSelection() },
                R.string.scan_document to { state.scanning = picked.filterNot { it.isVideo }; state.clearSelection() }))
    }
}

/** Fotos (by day), an album, a memory, the search results or the trash: one grid with its own header. */
@Composable private fun Grid(state: GalleryState, actions: GalleryActions, select: @Composable RowScope.() -> Unit, settings: @Composable RowScope.() -> Unit) {
    val title = when {
        state.target != null -> stringResource(R.string.pick_for, state.target!!)
        state.page == Page.SEARCH -> stringResource(R.string.search)
        state.page == Page.TRASH -> stringResource(R.string.trash)
        state.page == Page.MEMORIES -> state.memories.firstOrNull { it.id == state.memory }?.let { title(it) }.orEmpty()
        state.page == Page.PLACES -> state.placeList.firstOrNull { it.id == state.place }?.let {
            app.luma.gallery.data.ExifText.coordinates(it.latitude, it.longitude, listOf(stringResource(R.string.hemi_n), stringResource(R.string.hemi_s),
                stringResource(R.string.hemi_e), stringResource(R.string.hemi_w)), digits = 2) }.orEmpty()
        else -> state.album?.let { id -> (state.albums.first + state.albums.second).firstOrNull { it.id == id }?.let { albumName(it) } ?: id }
            ?: stringResource(R.string.photos)
    }
    val empty = when (state.page) {
        Page.SEARCH -> if (state.query.isBlank() || state.seeking == state.query) null else GridEmpty(Icons.Default.SearchOff, stringResource(R.string.search_empty_title),
            stringResource(R.string.search_none), stringResource(R.string.clear_search), onAction = { state.query = "" })
        Page.TRASH -> GridEmpty(Icons.Default.DeleteOutline, stringResource(R.string.trash_empty_title), stringResource(R.string.trash_empty))
        else -> GridEmpty(Icons.Default.PhotoLibrary, stringResource(R.string.photos_empty_title), stringResource(R.string.no_photos))
    }
    val back = state.album != null || state.page == Page.TRASH || state.memory != null || state.target != null || state.place != null
    val days: @Composable (Media) -> String? = { m -> if (state.page == Page.TRASH && m.expiresAt > 0) androidx.compose.ui.res.pluralStringResource(
        R.plurals.days_left, app.luma.gallery.data.Library.daysLeft(m), app.luma.gallery.data.Library.daysLeft(m)) else null }
    MediaGrid(state.visible, state.favorites, state.selected, empty,
        byDay = state.page == Page.PHOTOS && (state.album == null || state.album == app.luma.gallery.data.Library.builtIn(AlbumKind.ALL)),
        onTap = { if (state.target != null) state.select(it) else state.tap(it) }, onSelection = state::setSelection,
        zoom = state.zoom, onZoom = if (state.page == Page.PHOTOS && state.album == null) ({ z -> state.zoom = z }) else null, badge = days) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column {
                Header(title, if (back) ({ state.back() }) else null) {
                    if (state.target == null) {
                        if (back && state.page != Page.TRASH && state.visible.any { !it.isVideo }) Action(Icons.Default.Slideshow, R.string.slideshow) { state.slideshow = state.visible }
                        // A memory is exported as a PDF or a collage (of its first photos).
                        if (state.memory != null) {
                            Action(Icons.Default.PictureAsPdf, R.string.export_pdf) { state.pdfPages = state.visible.filterNot { it.isVideo } }
                            Action(Icons.Default.Dashboard, R.string.collage) { state.collage = state.visible.filterNot { it.isVideo }.take(app.luma.gallery.edit.Collages.MAX) }
                        }
                        select(); settings()
                    }
                }
                if (state.page == Page.SEARCH) { SearchBox(state.query, { state.query = it }); SeenSearch(state, actions) }
                if (state.page == Page.TRASH) Text(stringResource(R.string.trash_hint), Modifier.padding(horizontal = 22.dp, vertical = 4.dp),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = .6f))
            }
        }
    }
}
