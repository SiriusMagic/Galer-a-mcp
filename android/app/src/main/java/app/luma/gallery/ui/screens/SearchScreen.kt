package app.luma.gallery.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.luma.gallery.R

/** The search box: by file name or album, with the broom to clear it. */
@Composable fun SearchBox(query: String, onQuery: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        OutlinedTextField(query, onQuery, Modifier.fillMaxWidth(), singleLine = true, shape = CircleShape,
            leadingIcon = { Icon(Icons.Default.Search, null) }, placeholder = { Text(stringResource(R.string.search_hint)) },
            // The broom: clears the search in one tap (only while something is written).
            trailingIcon = if (query.isEmpty()) null else {
                { IconButton({ onQuery("") }) { Icon(Icons.Outlined.CleaningServices, stringResource(R.string.clear_search)) } }
            })
    }
}
