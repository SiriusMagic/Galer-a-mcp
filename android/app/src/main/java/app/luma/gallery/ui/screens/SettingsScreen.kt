package app.luma.gallery.ui.screens

import androidx.compose.material3.*
import com.zirakusa.familia.hub.HubIpc
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.luma.gallery.R
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import app.luma.gallery.data.SaveMode
import com.zirakusa.familia.ui.FamiliaPage
import com.zirakusa.familia.ui.FamiliaPageScreen
import com.zirakusa.familia.ui.FamiliaSettingsRows
import com.zirakusa.familia.ui.FamiliaMcp

/**
 * Ajustes: the family's settings from Stone (module `familia`): Temas y personalización
 * ([look]), Pantalla inmersiva, Idioma, Modo MCP (opens Arka), Opiniones y sugerencias and Sobre Galería.
 */
@Composable fun SettingsScreen(openArka: () -> Unit,
    modifier: Modifier = Modifier, look: @Composable ColumnScope.() -> Unit = {}, saveMode: SaveMode? = null,
    onSaveMode: (SaveMode?) -> Unit = {}, widgetOn: Boolean = true, onWidget: (Boolean) -> Unit = {},
    openHub: Boolean = false, onHubOpened: () -> Unit = {}, header: @Composable () -> Unit) {
    var page by rememberSaveable { mutableStateOf<FamiliaPage?>(null) }
    LaunchedEffect(openHub) { if (openHub) { page = FamiliaPage.HUB; onHubOpened() } }
    page?.let { shown ->
        FamiliaPageScreen(shown, { page = it }, look)
        return
    }
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 40.dp)) {
        header()
        val mcp = stringResource(if (HubIpc.enabled) com.zirakusa.familia.R.string.familia_hub_status_on else R.string.mcp_status_off)
        // «Galería»: how an edit is saved (ask, a new copy, or the original replaced after Android asks).
        var mode by remember { mutableStateOf(saveMode) }
        Group(stringResource(R.string.settings_gallery)) {
            Text(stringResource(R.string.settings_save_mode), color = MaterialTheme.colorScheme.onSurface.copy(alpha = .7f))
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(null to R.string.save_ask, SaveMode.COPY to R.string.save_copy, SaveMode.REPLACE to R.string.save_replace).forEach { (m, label) ->
                    FilterChip(mode == m, { mode = m; onSaveMode(m) }, { Text(stringResource(label)) })
                }
            }
            // The home-screen widget: off, the placed widgets say so instead of showing a photo.
            var widget by remember { mutableStateOf(widgetOn) }
            Row(Modifier.fillMaxWidth().padding(top = 12.dp).toggleable(widget, role = androidx.compose.ui.semantics.Role.Switch) { widget = it; onWidget(it) },
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.settings_widget))
                    Text(stringResource(R.string.settings_widget_hint), color = MaterialTheme.colorScheme.onSurface.copy(alpha = .7f), fontSize = 13.sp)
                }
                Switch(widget, null)
            }
        }
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) { FamiliaSettingsRows({ page = it }, FamiliaMcp(HubIpc.enabled, mcp, ipc = true) { page = FamiliaPage.HUB }) }
    }
}

@Composable fun Group(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp))
        .background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(20.dp)) {
        Text(title, fontSize = 18.sp, modifier = Modifier.padding(bottom = 6.dp))
        content()
    }
}
