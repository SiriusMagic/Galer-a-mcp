package app.luma.gallery.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.luma.gallery.R
import app.luma.gallery.ui.VaultStep

/** The rescue code, to write it down or to type it back. */
@Composable fun VaultCodeScreen(step: VaultStep, onDone: () -> Unit, onRescue: (String) -> Unit, header: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(bottom = 110.dp)) {
        header()
        Column(Modifier.padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            when (step) {
                is VaultStep.Code -> Code(step, onDone)
                is VaultStep.Rescue -> Rescue(step, onRescue)
            }
        }
    }
}

@Composable private fun Code(step: VaultStep.Code, onDone: () -> Unit) {
    var end by remember { mutableStateOf("") }
    Text(stringResource(R.string.vault_code_title), style = MaterialTheme.typography.titleLarge)
    Text(stringResource(R.string.vault_code_text))
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Text(rows(step.code), Modifier.padding(20.dp), fontFamily = FontFamily.Monospace, textAlign = TextAlign.Center, style = MaterialTheme.typography.headlineSmall)
    }
    Text(stringResource(R.string.vault_code_limits), color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (step.first) CodeField(end, stringResource(R.string.vault_code_type), false) { end = it.take(4) }
    Button(onDone, Modifier.align(), enabled = !step.first || end.equals(step.code.takeLast(4), ignoreCase = true)) {
        Text(stringResource(if (step.first) R.string.vault_code_done else R.string.vault_code_close))
    }
}

@Composable private fun Rescue(step: VaultStep.Rescue, onRescue: (String) -> Unit) {
    var code by remember { mutableStateOf("") }
    Text(stringResource(R.string.vault_rescue_title), style = MaterialTheme.typography.titleLarge)
    Text(stringResource(R.string.vault_rescue_text))
    CodeField(code, if (step.wrong) stringResource(R.string.vault_rescue_wrong) else stringResource(R.string.vault_rescue_label), step.wrong) { code = it.take(60) }
    Button({ onRescue(code) }, Modifier.align(), enabled = code.count { it.isLetterOrDigit() } >= 28) { Text(stringResource(R.string.vault_rescue_open)) }
}

/** The password keyboard: it learns nothing. The code itself stays visible. */
@Composable private fun CodeField(value: String, label: String, error: Boolean, onChange: (String) -> Unit) =
    OutlinedTextField(value, onChange, Modifier.fillMaxWidth(), label = { Text(label) }, isError = error,
        keyboardOptions = KeyboardOptions(KeyboardCapitalization.Characters, autoCorrectEnabled = false, keyboardType = KeyboardType.Password))

private fun Modifier.align() = fillMaxWidth().wrapContentWidth(Alignment.CenterHorizontally)

/** «ABCD-EFGH-…», two groups in each line. */
internal fun rows(code: String) = code.split('-').chunked(2).joinToString("\n") { it.joinToString("  ") }
