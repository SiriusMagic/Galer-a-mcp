package app.luma.gallery

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

/** Read access to photos and videos only (never all files). Android 14+ may give access to a selection. */
object MediaAccess {
    fun permissions(): Array<String> = when {
        Build.VERSION.SDK_INT >= 34 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
        Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
        else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    /** «Ubicación de fotos» (Álbumes › Lugares): without it Android hides the GPS written in each photo. */
    const val LOCATION = Manifest.permission.ACCESS_MEDIA_LOCATION

    fun location(context: android.content.Context) =
        ContextCompat.checkSelfPermission(context, LOCATION) == PackageManager.PERMISSION_GRANTED

    fun granted(context: android.content.Context): Boolean = permissions().any {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }
}
