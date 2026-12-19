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
import app.luma.gallery.data.Slideshow
import app.luma.gallery.data.Transition
import coil.compose.AsyncImage

/**
 * «Presentación»: the photos one after another, full screen, with the screen kept on. A tap shows the controls:
 * pause, seconds per photo, transition (Fundido, Deslizar, Acercar) and music chosen from the phone (nothing is
 * downloaded; the song is only played, never copied).
 */
@Composable fun SlideshowScreen(items: List<Media>, onClose: () -> Unit) {
    var seconds by remember { mutableIntStateOf(3) }
    var transition by remember { mutableStateOf(Transition.KEN_BURNS) }
    var playing by remember { mutableStateOf(true) }
    var controls by remember { mutableStateOf(false) }
    var elapsed by remember { mutableLongStateOf(0L) }
    var music by remember { mutableStateOf<Uri?>(null) }
    val plan = remember(items, seconds, transition) { Slideshow.plan(items, seconds, transition) }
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
        Box(Modifier.fillMaxSize().background(Color.Black).clickable { controls = !controls }) {
            Slideshow.at(plan, elapsed)?.let { f ->
                val slide = transition == Transition.SLIDE
                Slide(plan.items[f.index], f.index, f.progress, if (slide) 1f else 1f - f.change, if (transition == Transition.SLIDE) -f.change else 0f, transition)
                f.next?.takeIf { f.change > 0f }?.let { n -> Slide(plan.items[n], n, 0f, if (transition == Transition.SLIDE) 1f else f.change, if (transition == Transition.SLIDE) 1f - f.change else 0f, transition) }
            }
            if (controls) Controls(playing, seconds, transition, music != null, { playing = !playing }, { seconds = it }, { transition = it },
                { if (music == null) pick.launch(arrayOf("audio/*")) else music = null }, onClose)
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

@Composable private fun BoxScope.Controls(playing: Boolean, seconds: Int, transition: Transition, withMusic: Boolean, onPlay: () -> Unit,
    onSeconds: (Int) -> Unit, onTransition: (Transition) -> Unit, onMusic: () -> Unit, onClose: () -> Unit) {
    IconButton(onClose, Modifier.align(Alignment.TopStart).statusBarsPadding().padding(12.dp)) { Icon(Icons.Default.Close, stringResource(R.string.close), tint = Color.White) }
    Column(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().background(Color.Black.copy(alpha = .6f)).padding(vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            IconButton({ onSeconds((seconds - 1).coerceAtLeast(Slideshow.MIN_SECONDS)) }) { Icon(Icons.Default.Remove, null, tint = Color.White) }
            Text(stringResource(R.string.slide_seconds, seconds), color = Color.White)
            IconButton({ onSeconds((seconds + 1).coerceAtMost(Slideshow.MAX_SECONDS)) }) { Icon(Icons.Default.Add, null, tint = Color.White) }
            IconButton(onPlay) { Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, stringResource(if (playing) R.string.pause else R.string.play), tint = Color.White) }
            TextButton(onMusic) { Text(stringResource(if (withMusic) R.string.slide_music_off else R.string.slide_music), color = Color.White) }
        }
        ChoiceRow(Transition.entries, transition, { stringResource(when (it) { Transition.FADE -> R.string.slide_fade; Transition.SLIDE -> R.string.slide_slide; Transition.KEN_BURNS -> R.string.slide_kenburns }) }, onTransition)
    }
}
