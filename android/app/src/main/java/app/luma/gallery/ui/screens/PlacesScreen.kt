package app.luma.gallery.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.luma.gallery.R
import app.luma.gallery.data.ExifText
import app.luma.gallery.data.Place
import coil.compose.AsyncImage
import kotlinx.coroutines.launch

/**
 * «Lugares»: what it does (GPS of the photos, no internet, no names), «Permitir ubicación de fotos» when Android hides
 * the GPS, «Buscar lugares» (reads the photos not read yet, with progress) and one card per place.
 */
@Composable fun PlacesScreen(places: List<Place>, read: Int, hasLocation: Boolean, onAllow: () -> Unit,
    find: suspend ((Int, Int) -> Unit) -> Unit, onOpen: (String) -> Unit, header: @Composable () -> Unit) {
    val scope = rememberCoroutineScope()
    var progress by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    val hemis = listOf(stringResource(R.string.hemi_n), stringResource(R.string.hemi_s), stringResource(R.string.hemi_e), stringResource(R.string.hemi_w))
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 120.dp)) {
        item { header() }
        item {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.places_hint))
                val p = progress
                when {
                    !hasLocation -> Button(onAllow) { Text(stringResource(R.string.places_allow)) }
                    p != null -> {
                        Text(stringResource(R.string.places_scanning, p.first, p.second))
                        LinearProgressIndicator({ if (p.second == 0) 0f else p.first.toFloat() / p.second }, Modifier.fillMaxWidth())
                    }
                    else -> Button({ scope.launch { progress = 0 to 0; try { find { d, t -> progress = d to t } } finally { progress = null } } }) {
                        Text(stringResource(R.string.places_scan))
                    }
                }
                if (read > 0 && places.isEmpty() && progress == null) Text(stringResource(R.string.places_empty), color = MaterialTheme.colorScheme.onSurface.copy(alpha = .7f))
            }
        }
        items(places, key = { it.id }) { place ->
            Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable { onOpen(place.id) }.padding(10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                AsyncImage(place.cover.uri, null, Modifier.size(72.dp).clip(RoundedCornerShape(14.dp)), contentScale = ContentScale.Crop)
                Column(Modifier.padding(start = 14.dp).weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Place, null, Modifier.size(18.dp))
                        Text(ExifText.coordinates(place.latitude, place.longitude, hemis, digits = 2), Modifier.padding(start = 4.dp), fontSize = 17.sp)
                    }
                    Text(pluralStringResource(R.plurals.photos_count, place.items.size, place.items.size), color = MaterialTheme.colorScheme.onSurface.copy(alpha = .6f))
                }
            }
        }
    }
}
