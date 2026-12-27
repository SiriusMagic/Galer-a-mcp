package app.luma.gallery.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.luma.gallery.data.Album
import app.luma.gallery.data.Hidden
import app.luma.gallery.data.Memories
import app.luma.gallery.data.Memory
import app.luma.gallery.data.Library
import app.luma.gallery.data.Media
import app.luma.gallery.data.AlbumPrefs
import app.luma.gallery.data.AlbumRules
import app.luma.gallery.data.Burst
import app.luma.gallery.data.Bursts
import app.luma.gallery.data.Place
import app.luma.gallery.data.Places
import app.luma.gallery.data.Twin
import app.luma.gallery.data.YearCover
import app.luma.gallery.index.Phrase

/** BURSTS, TWINS, PLACES and OTHERS hang from Álbumes. */
enum class Page { PHOTOS, ALBUMS, MEMORIES, SEARCH, TRASH, VAULT, SETTINGS, BURSTS, TWINS, PLACES, OTHERS }

/** The one owner of what the screens show; screens read it and call its actions. */
class GalleryState(favorites: Set<String> = emptySet(), private val saveFavorites: (Set<String>) -> Unit = {},
    albumPrefs: AlbumPrefs = AlbumPrefs(), private val saveAlbumPrefs: (AlbumPrefs) -> Unit = {},
    keptBursts: Set<String> = emptySet(), private val saveKept: (Set<String>) -> Unit = {},
    keptTwins: Set<String> = emptySet(), private val saveKeptTwins: (Set<String>) -> Unit = {}) {
    var media by mutableStateOf(emptyList<Media>()); private set
    var trash by mutableStateOf(emptyList<Media>()); private set
    var loaded by mutableStateOf(false); private set
    var favorites by mutableStateOf(favorites); private set
    var page by mutableStateOf(Page.PHOTOS); private set
    var album by mutableStateOf<String?>(null); private set
    var query by mutableStateOf("")
    var viewing by mutableStateOf<Media?>(null)
    /** The photo open in «Editar». */
    var editing by mutableStateOf<Media?>(null)
    /** The vault's contents, and whether the phone's lock was confirmed (it closes again when leaving it). */
    var hidden by mutableStateOf(emptyList<Hidden>()); private set
    var vaultOpen by mutableStateOf(false); private set
    var vaultPicked by mutableStateOf(emptySet<String>()); private set
    /** The rescue code, shown or asked, in place of the vault. */
    var vaultStep by mutableStateOf<VaultStep?>(null); private set
    /** Memory being looked at (Memorias tab). */
    var memory by mutableStateOf<String?>(null); private set
    /** Album the selection goes to after «+ Nuevo álbum» (the bar then offers Mover / Copiar to it). */
    var target by mutableStateOf<String?>(null); private set
    /** Pinch level of the Fotos grid. */
    var zoom by mutableStateOf(app.luma.gallery.data.Zoom.DAY)
    /** Order, «Otros» and covers of the albums; bursts kept whole; GPS found so far (Lugares). */
    var albumPrefs by mutableStateOf(albumPrefs); private set
    var keptBursts by mutableStateOf(keptBursts); private set
    var places by mutableStateOf<Map<String, Pair<Double, Double>?>>(emptyMap())
    /** The burst or place open (Álbumes › Ráfagas / Lugares). */
    var burst by mutableStateOf<String?>(null); private set
    var place by mutableStateOf<String?>(null); private set
    /** «Duplicadas y parecidas»: what the last search found (null: not searched yet), the group open and those kept whole. */
    private var foundTwins by mutableStateOf<List<Twin>?>(null)
    var twin by mutableStateOf<String?>(null); private set
    var keptTwins by mutableStateOf(keptTwins); private set

    /** Full-screen tools over everything: presentation, collage, scanner and video trim / GIF. */
    var slideshow by mutableStateOf<List<Media>?>(null)
    var collage by mutableStateOf<List<Media>?>(null)
    var scanning by mutableStateOf<List<Media>?>(null)
    var trimming by mutableStateOf<Media?>(null)
    /** «Exportar a PDF»: the photos to order before the PDF is made. */
    var pdfPages by mutableStateOf<List<Media>?>(null)
    /** What «Leer código QR» found ("" none; null: no dialog). */
    var qr by mutableStateOf<String?>(null)
    /** Keys picked with a long press; selection mode while not empty. */
    var selected by mutableStateOf(emptySet<String>()); private set

    /** What an AI asks, read and answered here. */
    val asks = AskDesk(this)
    /** Arka's notification: Ajustes opens on the page of the connection. */
    var openHub by mutableStateOf(false)
    /** Something is being made on the whole screen (an edit, a collage…): nothing interrupts it. */
    val working get() = editing != null || collage != null || scanning != null || trimming != null || pdfPages != null

    fun show(items: List<Media>, trashed: List<Media> = trash) {
        media = items; trash = trashed; loaded = true
        viewing = viewing?.let { v -> items.firstOrNull { it.key == v.key } }
        selected = selected.filterTo(HashSet()) { key -> items.any { it.key == key } || trashed.any { it.key == key } }
    }
    fun showHidden(items: List<Hidden>) { hidden = items; vaultPicked = vaultPicked.filterTo(HashSet()) { id -> items.any { it.id == id } } }
    fun showVaultStep(step: VaultStep?) { vaultStep = step; if (step != null) { page = Page.VAULT; selected = emptySet(); vaultPicked = emptySet() } }
    fun unlockVault() { vaultOpen = true; vaultStep = null; page = Page.VAULT; selected = emptySet() }
    fun lockVault() { closeVault(); if (page == Page.VAULT) page = Page.ALBUMS }
    private fun closeVault() { vaultOpen = false; vaultStep = null; vaultPicked = emptySet(); hidden = emptyList() }
    fun pickHidden(item: Hidden) { vaultPicked = if (item.id in vaultPicked) vaultPicked - item.id else vaultPicked + item.id }
    val hiddenPicked: List<Hidden> get() = hidden.filter { it.id in vaultPicked }
    fun clearHiddenPick() { vaultPicked = emptySet() }

    /** The memories, without the photos taken out of them («Quitar de esta memoria»). */
    val memories: List<Memory> get() = Memories.without(Memories.build(media), albumPrefs.memoryOut)
    /** «Quitar de esta memoria»: the picked photos leave the open memory (they stay in the gallery). */
    fun removeFromMemory() {
        val id = memory ?: return
        val keys = selected
        updateAlbums { it.copy(memoryOut = Memories.remove(it.memoryOut, id, keys)) }
        selected = emptySet()
        if (memories.none { it.id == id }) memory = null
    }
    fun openMemory(id: String?) { memory = id; selected = emptySet() }
    /** «+»: name a new album, then pick the photos for it in Fotos. */
    fun startNewAlbum(name: String) { target = name; page = Page.PHOTOS; album = null; selected = emptySet() }
    fun finishNewAlbum() { target = null; selected = emptySet() }

    val albums: Pair<List<Album>, List<Album>> get() = Library.albums(media, favorites)
    /** Built-in albums, the folders in the chosen order and the ones in «Otros» (covers as picked). */
    val arranged: Triple<List<Album>, List<Album>, List<Album>> get() = albums.let { (p, m) -> AlbumRules.arrange(p, m, media, albumPrefs) }
    val bursts: List<Burst> get() = Bursts.find(media, keptBursts)
    /** The groups found, with only what is still in the gallery (what was just deleted leaves them). */
    val twins: List<Twin>? get() = foundTwins?.let { all ->
        val here = media.associateBy { it.key }
        all.filterNot { it.id in keptTwins }.mapNotNull { t -> t.copy(items = t.items.mapNotNull { m -> here[m.key]?.takeIf { it.size == m.size && it.modified == m.modified } }).takeIf { it.items.size > 1 } }
    }
    fun showTwins(found: List<Twin>) { foundTwins = found }
    fun openTwin(id: String?) { twin = id; selected = emptySet() }
    /** «Conservar todas»: the group leaves the list until another photo joins it. */
    fun keepTwin(id: String) { keptTwins = keptTwins + id; saveKeptTwins(keptTwins); twin = null }
    val placeList: List<Place> get() = Places.group(media, places.mapNotNull { (k, v) -> v?.let { k to it } }.toMap())
    val years: List<YearCover> get() = AlbumRules.years(media, favorites, albumPrefs.covers)
    /** «Buscar por lo que se ve»: how the add-on is doing, and what it found for the phrase it was asked. */
    var sight by mutableStateOf(app.luma.gallery.data.SightState())
    /** The phrase the add-on is being asked (null: none): «Sin coincidencias» waits. */
    var seeking by mutableStateOf<String?>(null)
    private var seen by mutableStateOf<Pair<String, List<String>>?>(null)
    fun showSeen(phrase: String, found: List<Media>) { seen = phrase to found.map { it.key } }
    /** Search with a phrase («videos de marzo», «favoritas del verano pasado») or by name / album; then what looks like it. */
    val hits: List<Media> get() {
        val named = Phrase.search(query, media, favorites)
        val more = seen?.takeIf { it.first == query }?.second?.takeIf { it.isNotEmpty() } ?: return named
        val here = media.associateBy { it.key }; val already = named.mapTo(HashSet()) { it.key }
        return named + more.filter { it !in already }.mapNotNull { here[it] }
    }

    fun updateAlbums(change: (AlbumPrefs) -> AlbumPrefs) { albumPrefs = change(albumPrefs); saveAlbumPrefs(albumPrefs) }
    /** «Conservar todas»: the burst leaves the list. */
    /** Sliding a year's cover: the next (or previous) photo of that year becomes its cover. */
    fun slideYearCover(year: Int, delta: Int) {
        val current = years.firstOrNull { it.year == year }?.cover?.key
        AlbumRules.nextCover(media, year, current, delta)?.let { key -> updateAlbums { it.copy(covers = it.covers + ("year:$year" to key)) } }
    }
    fun keepBurst(id: String) { keptBursts = keptBursts + id; saveKept(keptBursts); burst = null }
    fun openBurst(id: String?) { burst = id; selected = emptySet() }
    fun openPlace(id: String?) { place = id; selected = emptySet() }
    /** What the grid shows on Fotos (or inside an album) and in the trash. */
    val visible: List<Media> get() = when (page) {
        Page.SEARCH -> hits
        Page.PLACES -> placeList.firstOrNull { it.id == place }?.items.orEmpty()
        Page.TRASH -> trash
        Page.MEMORIES -> memories.firstOrNull { it.id == memory }?.items.orEmpty()
        else -> Library.filter(media, favorites, album)
    }
    val selection: List<Media> get() = (media + trash).filter { it.key in selected }

    fun setFavorite(item: Media, on: Boolean) { if ((item.key in favorites) != on) toggleFavorite(item) }
    fun toggleFavorite(item: Media) { favorites = Library.toggle(favorites, item); saveFavorites(favorites) }
    /** Heart on several: all become favorites, unless all already were (then none is). */
    fun favoriteSelection() {
        val keys = selection.map { it.key }.toSet()
        favorites = if (favorites.containsAll(keys)) favorites - keys else favorites + keys
        saveFavorites(favorites); selected = emptySet()
    }

    fun select(item: Media) { selected = if (item.key in selected) selected - item.key else selected + item.key }
    /** Drag to select: what was picked before the drag plus the range swept so far. */
    fun setSelection(keys: Set<String>) { selected = keys }
    fun selectAll() { selected = visible.mapTo(HashSet()) { it.key } }
    fun clearSelection() { selected = emptySet() }
    /** A tap: picks while selecting, otherwise opens the viewer. */
    fun tap(item: Media) { if (selected.isNotEmpty()) select(item) else viewing = item }

    fun go(to: Page) {
        if (page == Page.VAULT && to != Page.VAULT) closeVault()
        page = to; album = null; memory = null; selected = emptySet(); target = null; burst = null; place = null; twin = null
    }
    fun openAlbum(id: String) { album = id; page = Page.PHOTOS; selected = emptySet() }
    /** Back: closes the viewer, the selection, the album, then returns to Fotos. False when there is nothing to close. */
    fun back(): Boolean = when {
        viewing != null -> { viewing = null; true }
        selected.isNotEmpty() -> { selected = emptySet(); true }
        vaultPicked.isNotEmpty() -> { vaultPicked = emptySet(); true }
        target != null -> { target = null; page = Page.ALBUMS; true }
        memory != null -> { memory = null; true }
        burst != null -> { burst = null; true }
        place != null -> { place = null; true }
        twin != null -> { twin = null; true }
        page == Page.BURSTS || page == Page.TWINS || page == Page.PLACES || page == Page.OTHERS -> { page = Page.ALBUMS; true }
        page == Page.VAULT && vaultOpen && vaultStep != null -> { vaultStep = null; true }
        page == Page.VAULT -> { lockVault(); true }
        album != null -> { album = null; page = Page.ALBUMS; true }
        page == Page.TRASH -> { page = Page.ALBUMS; true }
        page != Page.PHOTOS -> { page = Page.PHOTOS; true }
        else -> false
    }
}
