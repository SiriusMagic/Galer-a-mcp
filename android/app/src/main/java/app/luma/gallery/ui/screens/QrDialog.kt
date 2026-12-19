package app.luma.gallery.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.luma.gallery.R
import app.luma.gallery.data.Qr
import app.luma.gallery.data.QrKind

/**
 * «Leer código QR»: what the code in the photo says ([text] empty: none found), with «Abrir» for links, mail and phone
 * (in the app the person chooses; Luma itself never goes online) and «Copiar».
 */
@Composable fun QrDialog(text: String, onOpen: (String) -> Unit, onCopy: (String) -> Unit, onDismiss: () -> Unit) {
    val kind = if (text.isEmpty()) null else Qr.kind(text)
    AlertDialog(onDismiss, title = { Text(stringResource(R.string.qr_title)) },
        text = {
            Column {
                if (kind == null) Text(stringResource(R.string.qr_none))
                else {
                    if (kind == QrKind.WIFI) Qr.wifiName(text)?.let { Text(stringResource(R.string.qr_wifi, it)) }
                    SelectionContainer { Text(text) }
                }
            }
        },
        confirmButton = {
            when (kind) {
                null -> TextButton(onDismiss) { Text(stringResource(R.string.done)) }
                QrKind.LINK, QrKind.EMAIL, QrKind.PHONE -> TextButton({ onOpen(text) }) { Text(stringResource(R.string.qr_open)) }
                else -> TextButton({ onCopy(text) }) { Text(stringResource(R.string.qr_copy)) }
            }
        },
        dismissButton = {
            if (kind == QrKind.LINK || kind == QrKind.EMAIL || kind == QrKind.PHONE) TextButton({ onCopy(text) }) { Text(stringResource(R.string.qr_copy)) }
        })
}
