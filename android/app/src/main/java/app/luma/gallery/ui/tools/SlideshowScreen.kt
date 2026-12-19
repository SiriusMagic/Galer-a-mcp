package app.luma.gallery.ui.tools

import android.media.MediaPlayer
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.unit.dp
import app.luma.gallery.R
import app.luma.gallery.data.Media
import app.luma.gallery.data.SlideAspect
import app.luma.gallery.data.SlideTheme
import app.luma.gallery.data.Slideshow
import app.luma.gallery.data.SlideshowPlan
import app.luma.gallery.data.Transition
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import coil.compose.AsyncImage

/**
 * «Presentación»: the photos one after another, full screen, with the screen kept on. A tap shows the controls:
 * pause, seconds per photo, transition (Fundido, Deslizar, Acercar), theme (Clásico, Claro, Película), shape (pantalla,
 * 16:9, 9:16, 1:1) and music chosen from the phone (nothing is downloaded; the song is only played, never copied).
 */
@Composable fun SlideshowScreen(items: List<Media>, onClose: () -> Unit) {
    var seconds by remember { mutableIntStateOf(3) }
    var transition by remember { mutableStateOf(Transition.KEN_BURNS) }
    var theme by remember { mutableStateOf(SlideTheme.CLASSIC) }
    var aspect by remember { mutableStateOf(SlideAspect.FULL) }
    var playing by remember { mutableStateOf(true) }
    var controls by remember { mutableStateOf(false) }
    var elapsed by remember { mutableLongStateOf(0L) }
    var music by remember { mutableStateOf<Uri?>(null) }
    val plan = remember(items, seconds, transition, theme, aspect) { Slideshow.plan(items, seconds, transition).copy(theme = theme, aspect = aspect) }
    val context = LocalContext.current
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { music = it }
    val view = LocalView.current
    DisposableEffect(view) { view.keepScreenOn = true; onDispose { view.keepScreenOn = false } }
    LaunchedEffect(playing, plan) {
        var last = withFrameMillis { it }
        while (playing) withFrameMillis { now -> elapsed += now - last; last = now }
    }
    DisposableEffect(music, playing) {
        val player = music?.let { runCatching { MediaPlayer.create(context, it)?.apply { isLooping = true } }.getOrNull() }
        if (playing) player?.start()
        onDispose { player?.release() }
    }
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        BackHandler(onBack = onClose)
        BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black).clickable { controls = !controls }) {
            Stage(plan, elapsed, constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
            if (controls) Controls(SlideChoices(playing, seconds, transition, theme, aspect, music != null), { playing = !playing }, { seconds = it },
                { transition = it }, { theme = it }, { aspect = it }, { if (music == null) pick.launch(arrayOf("audio/*")) else music = null }, onClose)
        }
    }
}

/** The show inside its frame ([Slideshow.frame]), with the theme's background, margin and (Película) the date. */
@Composable private fun Stage(plan: SlideshowPlan, elapsed: Long, width: Float, height: Float) {
    val (left, top, w, h) = Slideshow.frame(plan.aspect, width, height)
    val back = if (plan.theme == SlideTheme.LIGHT) Color.White else Color.Black
    with(LocalDensity.current) {
        Box(Modifier.offset(left.toDp(), top.toDp()).size(w.toDp(), h.toDp()).background(back).padding((minOf(w, h) * Slideshow.margin(plan.theme)).toDp())
            .graphicsLayer { clip = true }) {
            Slideshow.at(plan, elapsed)?.let { f ->
                val slide = plan.transition == Transition.SLIDE
                Slide(plan.items[f.index], f.index, f.progress, if (slide) 1f else 1f - f.change, if (slide) -f.change else 0f, plan.transition)
                f.next?.takeIf { f.change > 0f }?.let { n -> Slide(plan.items[n], n, 0f, if (slide) 1f else f.change, if (slide) 1f - f.change else 0f, plan.transition) }
                if (plan.theme == SlideTheme.FILM) Text(Instant.ofEpochMilli(plan.items[f.index].takenAt).atZone(ZoneId.systemDefault()).toLocalDate()
                    .format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG)), Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .background(Color.Black.copy(alpha = .55f)).padding(8.dp), color = Color.White, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable private fun Slide(item: Media, index: Int, progress: Float, alpha: Float, shift: Float, transition: Transition) {
    val (scale, dx, dy) = if (transition == Transition.KEN_BURNS) Slideshow.kenBurns(index, progress) else Triple(1f, 0f, 0f)
    AsyncImage(item.uri, item.name, Modifier.fillMaxSize().graphicsLayer {
        this.alpha = alpha; scaleX = scale; scaleY = scale
        translationX = (dx + shift) * size.width; translationY = dy * size.height
    }, contentScale = if (transition == Transition.KEN_BURNS) ContentScale.Crop else ContentScale.Fit)
}

