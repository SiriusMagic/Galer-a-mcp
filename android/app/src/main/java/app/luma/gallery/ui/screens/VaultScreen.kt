package app.luma.gallery.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.luma.gallery.R
import app.luma.gallery.data.Hidden
import com.zirakusa.familia.ui.FamiliaEmptyState

/** Bóveda: what you hid, only after the phone's lock. Tap to pick; then Restaurar or Borrar para siempre. */
@Composable fun VaultScreen(items: List<Hidden>, picked: Set<String>, onPick: (Hidden) -> Unit,
    picture: suspend (Hidden) -> Bitmap?, onCode: () -> Unit, modifier: Modifier = Modifier, header: @Composable () -> Unit) {
    LazyVerticalGrid(GridCells.Fixed(4), modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 110.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column {
                header()
                TextButton(onCode, Modifier.padding(horizontal = 10.dp)) { Text(stringResource(R.string.vault_code_again)) }
                if (items.isEmpty()) FamiliaEmptyState(Icons.Default.Lock, stringResource(R.string.vault_empty_title), stringResource(R.string.vault_empty),
                    Modifier.padding(top = 24.dp))
                else Text(stringResource(R.string.vault_hint), Modifier.padding(horizontal = 22.dp, vertical = 8.dp),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = .6f))
            }
        }
        items(items, key = { it.id }) { item ->
            val on = item.id in picked
            SelectableTile(picked.isNotEmpty(), on, Modifier.fillMaxWidth().aspectRatio(1f).clickable { onPick(item) }) {
                // Decrypted for this tile and never kept by the image loader.
                val small by produceState<Bitmap?>(null, item) { value = picture(item) }
                small?.let { Image(it.asImageBitmap(), item.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                    ?: Icon(Icons.Default.Lock, item.name, Modifier.align(Alignment.Center), tint = MaterialTheme.colorScheme.outline)
                if (item.isVideo && small != null) Icon(Icons.Default.PlayCircle, null, Modifier.align(Alignment.Center), tint = Color.White)
            }
        }
    }
}
