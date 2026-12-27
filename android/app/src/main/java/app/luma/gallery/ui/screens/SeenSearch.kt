package app.luma.gallery.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.luma.gallery.R
import app.luma.gallery.index.Phrase
import app.luma.gallery.ui.GalleryActions
import app.luma.gallery.ui.GalleryState
import kotlinx.coroutines.delay

/** Under the search box: asks the add-on for the photos that look like the phrase, and says how it is doing. */
@Composable fun SeenSearch(state: GalleryState, actions: GalleryActions) {
    val s = state.sight
    val usable = s.installed && s.left < s.total
    LaunchedEffect(state.query, usable) {
        val phrase = state.query
        if (!usable || Phrase.parse(phrase).look.length < 2) return@LaunchedEffect
        state.seeking = phrase
        try {
            delay(TYPING_MS) // not for every letter
            actions.searchSeen(phrase)?.let { state.showSeen(phrase, it) }
        } finally { if (state.seeking == phrase) state.seeking = null }
    }
    if (state.seeking != null) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 8.dp))
    else if (state.query.isBlank() && s.total > 0) SightCard(state, actions)
}

@Composable private fun SightCard(state: GalleryState, actions: GalleryActions) {
    val s = state.sight
    if (s.hidden && !s.installed || s.installed && s.left == 0) return
    Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp))
        .background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(R.string.sight_title), style = MaterialTheme.typography.titleMedium)
        when {
            !s.installed -> {
                Text(stringResource(R.string.sight_missing))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    actions.openStore?.let { Button(it) { Text(stringResource(R.string.sight_store)) } }
                    TextButton(actions.hideSight) { Text(stringResource(R.string.sight_no)) }
                }
            }
            !s.on -> {
                Text(pluralStringResource(R.plurals.sight_hint, s.left, s.left))
                Button({ actions.readSeen(true) }) { Text(stringResource(R.string.sight_start)) }
            }
            else -> {
                Text(stringResource(R.string.sight_progress, s.total - s.left, s.total))
                LinearProgressIndicator({ (s.total - s.left).toFloat() / s.total }, Modifier.fillMaxWidth())
                Text(stringResource(when { s.silent -> R.string.sight_silent; s.hot -> R.string.sight_hot; else -> R.string.sight_going }), fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = .7f))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (s.silent) Button({ actions.readSeen(true) }) { Text(stringResource(R.string.sight_retry)) }
                    OutlinedButton({ actions.readSeen(false) }) { Text(stringResource(R.string.sight_pause)) }
                }
            }
        }
    }
}

private const val TYPING_MS = 450L
