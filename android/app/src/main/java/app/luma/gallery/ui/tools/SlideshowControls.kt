package app.luma.gallery.ui.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.luma.gallery.R
import app.luma.gallery.data.SlideAspect
import app.luma.gallery.data.SlideTheme
import app.luma.gallery.data.Slideshow
import app.luma.gallery.data.Transition

/** What the presentation's controls show. */
data class SlideChoices(val playing: Boolean, val seconds: Int, val transition: Transition, val theme: SlideTheme, val aspect: SlideAspect, val music: Boolean)

/** «Presentación» › controls: close, seconds, pause, music, and the rows of transition, theme and shape. */
@Composable fun BoxScope.Controls(c: SlideChoices, onPlay: () -> Unit, onSeconds: (Int) -> Unit, onTransition: (Transition) -> Unit,
    onTheme: (SlideTheme) -> Unit, onAspect: (SlideAspect) -> Unit, onMusic: () -> Unit, onClose: () -> Unit) {
    IconButton(onClose, Modifier.align(Alignment.TopStart).statusBarsPadding().padding(12.dp)) { Icon(Icons.Default.Close, stringResource(R.string.close), tint = Color.White) }
    Column(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().background(Color.Black.copy(alpha = .6f)).padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            IconButton({ onSeconds((c.seconds - 1).coerceAtLeast(Slideshow.MIN_SECONDS)) }) { Icon(Icons.Default.Remove, null, tint = Color.White) }
            Text(stringResource(R.string.slide_seconds, c.seconds), color = Color.White)
            IconButton({ onSeconds((c.seconds + 1).coerceAtMost(Slideshow.MAX_SECONDS)) }) { Icon(Icons.Default.Add, null, tint = Color.White) }
            IconButton(onPlay) { Icon(if (c.playing) Icons.Default.Pause else Icons.Default.PlayArrow, stringResource(if (c.playing) R.string.pause else R.string.play), tint = Color.White) }
            TextButton(onMusic) { Text(stringResource(if (c.music) R.string.slide_music_off else R.string.slide_music), color = Color.White) }
        }
        ChoiceRow(Transition.entries, c.transition, { stringResource(when (it) { Transition.FADE -> R.string.slide_fade; Transition.SLIDE -> R.string.slide_slide; Transition.KEN_BURNS -> R.string.slide_kenburns }) }, onTransition)
        ChoiceRow(SlideTheme.entries, c.theme, { stringResource(when (it) { SlideTheme.CLASSIC -> R.string.slide_theme_classic; SlideTheme.LIGHT -> R.string.slide_theme_light; SlideTheme.FILM -> R.string.slide_theme_film }) }, onTheme)
        ChoiceRow(SlideAspect.entries, c.aspect, { if (it == SlideAspect.FULL) stringResource(R.string.slide_aspect_full) else "${it.w}:${it.h}" }, onAspect)
    }
}
