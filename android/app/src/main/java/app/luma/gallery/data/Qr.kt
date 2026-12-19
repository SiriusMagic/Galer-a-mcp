package app.luma.gallery.data

import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader

/** What a QR code holds, so the screen offers the right action (open, write, call, or copy). */
enum class QrKind { LINK, EMAIL, PHONE, WIFI, TEXT }

/**
 * «Leer código QR»: finds and reads a QR code in a photo's pixels with ZXing (open source, on the phone, no network).
 * Pure, tested.
 */
object Qr {
    /** The text of the QR code in [pixels] (ARGB, [w]×[h]), or null when there is none or it can't be read. */
    fun read(pixels: IntArray, w: Int, h: Int): String? = runCatching {
        val bitmap = BinaryBitmap(HybridBinarizer(RGBLuminanceSource(w, h, pixels)))
        QRCodeReader().decode(bitmap, mapOf(DecodeHintType.TRY_HARDER to true)).text
    }.getOrNull()?.takeIf { it.isNotBlank() }

    fun kind(text: String): QrKind {
        val t = text.trim().lowercase()
        return when {
            t.startsWith("http://") || t.startsWith("https://") -> QrKind.LINK
            t.startsWith("mailto:") -> QrKind.EMAIL
            t.startsWith("tel:") -> QrKind.PHONE
            t.startsWith("wifi:") -> QrKind.WIFI
            else -> QrKind.TEXT
        }
    }

    /** A Wi-Fi code's network name (WIFI:S:<name>;…), or null. */
    fun wifiName(text: String): String? = Regex("(?i)(?:^WIFI:|;)S:((?:\\\\.|[^;])*)").find(text)?.groupValues?.get(1)?.replace(Regex("\\\\(.)"), "$1")
}
