package app.luma.gallery.ui.screens

import androidx.compose.material3.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.luma.gallery.R
import app.luma.gallery.ui.theme.Accent
import app.luma.gallery.ui.theme.ThemeMode
import androidx.compose.foundation.layout.ColumnScope
import com.zirakusa.familia.ui.LookPage
import com.zirakusa.familia.ui.ThemeChoices
import com.zirakusa.familia.ui.AccentChoices
import app.luma.gallery.IconCard
import androidx.compose.material3.MaterialTheme

/**
 * Ajustes › Temas y personalización: the family's page (module `familia`, copied from Stone) with Luma's themes, its
 * accents (light or dark shade, as drawn) plus Stone's «Mío», and the icon. «Restablecer» brings back SYSTEM and SALVIA.
 */
@Composable fun ColumnScope.AppLook(mode: ThemeMode, accent: Accent, onMode: (ThemeMode) -> Unit, onAccent: (Accent) -> Unit) {
    val dark = mode == ThemeMode.DARK || (mode == ThemeMode.SYSTEM && isSystemInDarkTheme())
    LookPage(theme = {
        ThemeChoices(listOf(R.string.theme_system, R.string.theme_light, R.string.theme_dark).map { stringResource(it) }, mode.ordinal) {
            onMode(ThemeMode.entries[it])
        }
    }, accent = {
        AccentChoices(Accent.entries.map { if (dark) it.dark else it.light }, Accent.entries.map { accentName(it) }, accent.ordinal) {
            onAccent(Accent.entries[it])
        }
    }, icon = {
        IconCard(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.colorScheme.onSurface, MaterialTheme.colorScheme.onSurfaceVariant,
            MaterialTheme.colorScheme.primary)
    }, onReset = { onMode(ThemeMode.SYSTEM); onAccent(Accent.SALVIA) })
}

@Composable private fun accentName(a: Accent) = stringResource(when (a) {
    Accent.SALVIA -> R.string.accent_sage; Accent.OCEANO -> R.string.accent_ocean; Accent.ATARDECER -> R.string.accent_sunset
    Accent.LAVANDA -> R.string.accent_lavender; Accent.GRAFITO -> R.string.accent_graphite
})
