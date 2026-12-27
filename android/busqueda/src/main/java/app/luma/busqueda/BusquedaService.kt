package app.luma.busqueda

import android.app.ActivityManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Binder
import android.os.IBinder

/**
 * Responde solo a Luma, y solo si está firmada con la misma clave; se comprueba en cada llamada. No guarda nada: ni la foto ni la
 * frase ni los números. Sin permisos, así que no puede ver la galería ni usar internet.
 */
class BusquedaService : Service() {
    /** Con menos de 5 GB de memoria, un modelo cada vez (unos 150 MB cada uno). */
    private val uno by lazy {
        ActivityManager.MemoryInfo().also { getSystemService(ActivityManager::class.java).getMemoryInfo(it) }.totalMem < 5_000_000_000
    }

    private val responde = object : IBusqueda.Stub() {
        override fun modelo(): Int { soloLuma(); return Motor.MODELO }
        override fun foto(pixeles: IntArray?): ByteArray? { soloLuma(); return pixeles?.let { Motor.foto(this@BusquedaService, it, uno) } }
        override fun texto(frase: String?): ByteArray? { soloLuma(); return frase?.take(LETRAS)?.let { Motor.texto(this@BusquedaService, it, uno) } }
    }

    private fun soloLuma() { if (!deLuma(this, Binder.getCallingUid())) throw SecurityException("Solo para Luma") }

    override fun onBind(intent: Intent): IBinder = responde
    override fun onDestroy() {
        // En otro hilo: si una foto estaba a medias, hay que esperarla.
        Thread { Motor.suelta() }.start()
        super.onDestroy()
    }

    companion object {
        const val LUMA = "app.luma.gallery"
        private const val LETRAS = 400

        fun deLuma(context: Context, uid: Int): Boolean = context.packageManager.getPackagesForUid(uid)?.contains(LUMA) == true &&
            context.packageManager.checkSignatures(context.packageName, LUMA) == PackageManager.SIGNATURE_MATCH
    }
}
