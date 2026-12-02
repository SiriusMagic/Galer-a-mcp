package app.luma.gallery.ui.screens

import androidx.compose.material3.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.luma.gallery.R
import app.luma.gallery.ui.IndexStatus
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.zirakusa.familia.ui.FamiliaPage
import com.zirakusa.familia.ui.FamiliaPageScreen
import com.zirakusa.familia.ui.FamiliaSettingsRows
import com.zirakusa.familia.ui.FamiliaMcp
import app.luma.gallery.mcp.McpMode
import app.luma.gallery.mcp.RelayLink

/**
 * Ajustes: Luma's content analysis, then the family's settings from Stone (module `familia`): Temas y personalización
 * ([look]), Pantalla inmersiva, Idioma, Modo MCP (opens Arka), Opiniones y sugerencias and Sobre Galería.
 */
@Composable fun SettingsScreen(status: IndexStatus, onIndexNow: () -> Unit, onStop: () -> Unit, onClear: () -> Unit, openArka: () -> Unit,
    modifier: Modifier = Modifier, look: @Composable ColumnScope.() -> Unit = {}, header: @Composable () -> Unit) {
    var page by rememberSaveable { mutableStateOf<FamiliaPage?>(null) }
    page?.let { shown ->
        FamiliaPageScreen(shown, { page = it }, look)
        return
    }
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 40.dp)) {
        header()
        Group(stringResource(R.string.index_title)) {
            Text(stringResource(R.string.index_hint), color = MaterialTheme.colorScheme.onSurface.copy(alpha = .7f))
            Text(pluralStringResource(R.plurals.index_progress, status.analyzed, status.analyzed, status.total), Modifier.padding(top = 8.dp),
                color = MaterialTheme.colorScheme.primary)
            if (status.running) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
            Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (status.running) OutlinedButton(onStop) { Text(stringResource(R.string.index_stop)) }
                else Button(onIndexNow, enabled = status.analyzed < status.total) { Text(stringResource(R.string.index_now)) }
                TextButton(onClear, enabled = status.analyzed > 0) { Text(stringResource(R.string.index_clear)) }
            }
        }
        val mcp = stringResource(when {
            !McpMode.remote -> R.string.mcp_status_off
            McpMode.state == RelayLink.State.ONLINE -> R.string.mcp_online
            McpMode.state == RelayLink.State.CONNECTING -> R.string.mcp_connecting
            else -> R.string.mcp_offline
        })
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) { FamiliaSettingsRows({ page = it }, FamiliaMcp(McpMode.remote, mcp, openArka)) }
    }
}

@Composable fun Group(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp))
        .background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(20.dp)) {
        Text(title, fontSize = 18.sp, modifier = Modifier.padding(bottom = 6.dp))
        content()
    }
}
