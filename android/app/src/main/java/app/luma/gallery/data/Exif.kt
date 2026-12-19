package app.luma.gallery.data

import android.content.ContentResolver
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import java.util.Locale

/** What the camera wrote in a photo (EXIF). Unknown values are null. */
data class ExifFacts(
    val make: String? = null, val model: String? = null,
    /** f-number, e.g. 1.8. */
    val aperture: Double? = null,
    /** Seconds, e.g. 0.008 for 1/125 s. */
    val exposure: Double? = null,
    val iso: Int? = null,
    /** Real focal length in mm and its 35 mm equivalent. */
    val focal: Double? = null, val focal35: Int? = null,
    /** The raw EXIF Flash value (bit 0: fired; bits 3–4: mode). */
    val flash: Int? = null,
    /** 0 auto, 1 manual. */
    val whiteBalance: Int? = null,
    /** EXIF ExposureProgram (1 manual, 2 normal, 3 aperture priority, 4 shutter priority…). */
    val program: Int? = null,
    val latitude: Double? = null, val longitude: Double? = null,
    val software: String? = null,
) {
    val camera: String? get() = listOfNotNull(make?.trim(), model?.trim()).filter { it.isNotEmpty() }.let { parts ->
        when {
            parts.isEmpty() -> null
            parts.size == 2 && parts[1].startsWith(parts[0], true) -> parts[1]
            else -> parts.joinToString(" ")
        }
    }
    val hasLocation get() = latitude != null && longitude != null && !(latitude == 0.0 && longitude == 0.0)
}

/** How the flash behaved, from EXIF's Flash bits. */
enum class FlashState { FIRED, FIRED_AUTO, OFF, AUTO_NOT_FIRED, NOT_FIRED }

/** The numbers as they are written on cameras; pure, tested. */
object ExifText {
    fun aperture(f: Double) = "f/" + trim(f, 1)

    /** «1/120 s» below a second, «2 s» or «1.5 s» above. */
    fun exposure(s: Double): String = when {
        s <= 0 -> "—"
        s < 1 -> "1/" + Math.round(1 / s) + " s"
        else -> trim(s, 1) + " s"
    }

    fun focal(mm: Double, eq35: Int?) = trim(mm, 1) + " mm" + (eq35?.takeIf { it > 0 }?.let { " · $it mm (35 mm)" } ?: "")

    fun flash(value: Int): FlashState {
        val fired = value and 1 == 1
        val mode = (value shr 3) and 3
        return when {
            fired && mode == 3 -> FlashState.FIRED_AUTO
            fired -> FlashState.FIRED
            mode == 2 -> FlashState.OFF
            mode == 3 -> FlashState.AUTO_NOT_FIRED
            else -> FlashState.NOT_FIRED
        }
    }

    /** «0.2153° S, 78.5012° W» style: [hemis] gives the local letters for N, S, E, W. */
    fun coordinates(lat: Double, lon: Double, hemis: List<String> = listOf("N", "S", "E", "W"), digits: Int = 4): String =
        trim(kotlin.math.abs(lat), digits) + "° " + (if (lat >= 0) hemis[0] else hemis[1]) + ", " +
            trim(kotlin.math.abs(lon), digits) + "° " + (if (lon >= 0) hemis[2] else hemis[3])

    private fun trim(v: Double, digits: Int) = String.format(Locale.ROOT, "%.${digits}f", v).trimEnd('0').trimEnd('.')
}

/** Reads [ExifFacts] from a photo. With «ubicación de fotos» allowed, Android leaves the GPS in (otherwise it is hidden). */
object ExifReader {
    fun read(resolver: ContentResolver, uri: Uri, withLocation: Boolean): ExifFacts? = runCatching {
        val source = if (withLocation && Build.VERSION.SDK_INT >= 29) runCatching { MediaStore.setRequireOriginal(uri) }.getOrDefault(uri) else uri
        val stream = runCatching { resolver.openInputStream(source) }.getOrNull() ?: resolver.openInputStream(uri)
        stream.use { input ->
            val e = ExifInterface(requireNotNull(input))
            val latLong = FloatArray(2).takeIf { e.getLatLong(it) }
            ExifFacts(
                make = e.getAttribute(ExifInterface.TAG_MAKE), model = e.getAttribute(ExifInterface.TAG_MODEL),
                aperture = e.getAttributeDouble(ExifInterface.TAG_F_NUMBER, -1.0).takeIf { it > 0 },
                exposure = e.getAttributeDouble(ExifInterface.TAG_EXPOSURE_TIME, -1.0).takeIf { it > 0 },
                iso = e.getAttributeInt(ExifInterface.TAG_ISO_SPEED_RATINGS, -1).takeIf { it > 0 },
                focal = e.getAttributeDouble(ExifInterface.TAG_FOCAL_LENGTH, -1.0).takeIf { it > 0 },
                focal35 = e.getAttributeInt(ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM, -1).takeIf { it > 0 },
                flash = e.getAttributeInt(ExifInterface.TAG_FLASH, -1).takeIf { it >= 0 },
                whiteBalance = e.getAttributeInt(ExifInterface.TAG_WHITE_BALANCE, -1).takeIf { it >= 0 },
                program = e.getAttributeInt(ExifInterface.TAG_EXPOSURE_PROGRAM, -1).takeIf { it > 0 },
                latitude = latLong?.get(0)?.toDouble(), longitude = latLong?.get(1)?.toDouble(),
                software = e.getAttribute(ExifInterface.TAG_SOFTWARE),
            )
        }
    }.getOrNull()
}
