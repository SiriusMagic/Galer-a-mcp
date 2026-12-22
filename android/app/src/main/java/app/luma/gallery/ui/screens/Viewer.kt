package app.luma.gallery.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import app.luma.gallery.ui.components.BurstHeartButton
import app.luma.gallery.ui.components.ZoomableBox
import app.luma.gallery.ui.components.liquidGlass
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.luma.gallery.R
import app.luma.gallery.data.Media
import app.luma.gallery.ui.theme.LumaColors
import coil.compose.AsyncImage
import com.zirakusa.familia.Familia
import com.zirakusa.familia.ImmersiveEffect
import java.text.DateFormat
import java.util.Date

/** What the viewer's buttons do; the screen only reports them. */
class ViewerActions(val favorite: (Media) -> Unit, val share: (Media) -> Unit, val edit: (Media) -> Unit,
    val delete: ((Media) -> Unit)?, val wallpaper: (Media) -> Unit = {},
    val copy: (Media) -> Unit = {}, val openWith: (Media) -> Unit = {}, val toAlbum: (Media) -> Unit = {},
    val hide: (Media) -> Unit = {}, val pdf: (Media) -> Unit = {},
    val exif: suspend (Media) -> app.luma.gallery.data.ExifFacts? = { null },
    /** «Usar como portada del álbum» (only inside an album) and «… de <año>». */
    val albumCover: ((Media) -> Unit)? = null, val yearCover: (Media) -> Unit = {},
    val scan: (Media) -> Unit = {}, val motion: (Media) -> Unit = {}, val motionOff: (Media) -> Unit = {}, val qr: (Media) -> Unit = {}, val slideshow: (Media) -> Unit = {},
    val hasOriginal: (Media) -> Boolean = { false }, val restoreOriginal: (Media) -> Unit = {})

/**
 * Full screen, black, swipe between items; date on top; share · heart · edit · delete · more at the bottom.
 * One tap on the photo clears the view (buttons, bars, menu and the phone's status and navigation bars); another
 * tap brings them back.
 */
@Composable fun Viewer(items: List<Media>, start: Media, favorites: Set<String>, actions: ViewerActions,
    onShowing: (Media) -> Unit, onClose: () -> Unit) {
    val first = items.indexOfFirst { it.key == start.key }.coerceAtLeast(0)
    val pager = rememberPagerState(first) { items.size }
    var menu by remember { mutableStateOf(false) }
    var details by remember { mutableStateOf(false) }
    /** Clean view: only the photo, nothing on top. */
    var clean by rememberSaveable { mutableStateOf(false) }
    val toggle = { clean = !clean; menu = false }
    /** The video playing inside Luma (only the page on screen plays). */
    var playing by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(pager, items) { snapshotFlow { pager.currentPage }.collect { items.getOrNull(it)?.let(onShowing) } }
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        ImmersiveEffect(clean || Familia.immersive)
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            HorizontalPager(pager, Modifier.fillMaxSize(), key = { items[it].key }) { page ->
                val item = items[page]
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    if (item.isVideo && playing == item.key && pager.currentPage == page) VideoPlayer(item.uri, Modifier.fillMaxSize().padding(bottom = 90.dp))
                    else {
                        ZoomableBox(item.width, item.height, Modifier.fillMaxSize(), onTap = toggle) {
                            AsyncImage(item.uri, item.name, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                        }
                        if (item.isVideo && !clean) Icon(Icons.Default.PlayCircle, stringResource(R.string.play),
                            Modifier.size(72.dp).clip(CircleShape).clickable { playing = item.key }, tint = Color.White)
                    }
                }
            }
            val item = items.getOrNull(pager.currentPage) ?: start
            AnimatedVisibility(!clean, enter = fadeIn(), exit = fadeOut()) {
                Row(Modifier.statusBarsPadding().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClose, Modifier.size(48.dp).liquidGlass(CircleShape)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), tint = Color.White)
                    }
                    Column(Modifier.padding(start = 12.dp).liquidGlass(RoundedCornerShape(20.dp)).padding(horizontal = 16.dp, vertical = 6.dp)) {
                        Text(DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(item.takenAt)), color = Color.White, fontSize = 18.sp)
                        Text(DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(item.takenAt)), color = Color.White.copy(alpha = .75f), fontSize = 13.sp)
                    }
                }
            }
            AnimatedVisibility(!clean, Modifier.align(Alignment.BottomCenter), enter = fadeIn(), exit = fadeOut()) {
                Row(Modifier.navigationBarsPadding().padding(16.dp).fillMaxWidth()
                    .liquidGlass(RoundedCornerShape(32.dp)).padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly) {
                    val fav = item.key in favorites
                    Bar(Icons.Default.Share, R.string.share) { actions.share(item) }
                    BurstHeartButton(fav, { actions.favorite(item) }, stringResource(R.string.favorite),
                        iconSize = 28.dp, activeColor = LumaColors.Heart, inactiveColor = Color.White)
                    Bar(Icons.Default.Edit, R.string.edit) { actions.edit(item) }
                    actions.delete?.let { delete -> Bar(Icons.Default.Delete, R.string.delete) { delete(item) } }
                    Box {
                        Bar(Icons.Default.MoreVert, R.string.more) { menu = true }
                        DropdownMenu(menu, { menu = false }) {
                            Item(R.string.to_album) { menu = false; actions.toAlbum(item) }
                            Item(R.string.hide) { menu = false; actions.hide(item) }
                            if (!item.isVideo) Item(R.string.export_pdf) { menu = false; actions.pdf(item) }
                            Item(R.string.slideshow) { menu = false; actions.slideshow(item) }
                            if (!item.isVideo) Item(R.string.scan_document) { menu = false; actions.scan(item) }
                            if (!item.isVideo) Item(R.string.qr_read) { menu = false; actions.qr(item) }
                            if (!item.isVideo && (item.name.endsWith(".jpg", true) || item.name.endsWith(".jpeg", true))) {
                                Item(R.string.motion_extract) { menu = false; actions.motion(item) }
                                Item(R.string.motion_off) { menu = false; actions.motionOff(item) }
                            }
                            if (!item.isVideo && actions.hasOriginal(item)) Item(R.string.restore_original) { menu = false; actions.restoreOriginal(item) }
                            actions.albumCover?.let { set -> Item(R.string.use_as_album_cover) { menu = false; set(item) } }
                            val year = java.time.Instant.ofEpochMilli(item.takenAt).atZone(java.time.ZoneId.systemDefault()).year
                            DropdownMenuItem({ Text(stringResource(R.string.use_as_year_cover, year)) }, { menu = false; actions.yearCover(item) })
                            Item(R.string.details) { menu = false; details = true }
                            if (!item.isVideo) Item(R.string.wallpaper) { menu = false; actions.wallpaper(item) }
                            Item(R.string.copy_clipboard) { menu = false; actions.copy(item) }
                            Item(R.string.open_with) { menu = false; actions.openWith(item) }
                        }
                    }
                }
            }
            if (details) DetailsDialog(item, actions.exif) { details = false }
        }
    }
}

@Composable private fun Bar(icon: androidx.compose.ui.graphics.vector.ImageVector, label: Int, onClick: () -> Unit) {
    IconButton(onClick) { Icon(icon, stringResource(label), Modifier.size(28.dp), tint = Color.White) }
}

@Composable private fun Item(label: Int, onClick: () -> Unit) = DropdownMenuItem({ Text(stringResource(label)) }, onClick)
