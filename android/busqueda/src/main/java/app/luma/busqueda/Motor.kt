package app.luma.busqueda

import android.content.Context

/** El motor en Rust (`busqueda/motor`). Cada modelo se abre la primera vez que hace falta y se suelta al terminar. */
internal object Motor {
    init { System.loadLibrary("busqueda_motor") }

    @JvmStatic private external fun abre(cual: Int, fd: Int, desde: Long, largo: Long): Boolean
    @JvmStatic private external fun suelta(cual: Int)
    @JvmStatic private external fun foto(pixeles: IntArray): ByteArray?
    @JvmStatic private external fun texto(frase: String): ByteArray?

    /** Sube al cambiar el modelo: Luma vuelve a leer las fotos. */
    const val MODELO = 1
    const val LADO = 256
    private const val FOTO = 0
    private const val TEXTO = 1

    private fun abre(context: Context, cual: Int) = runCatching {
        context.assets.openFd(if (cual == FOTO) "foto.modelo" else "texto.modelo").use { abre(cual, it.parcelFileDescriptor.fd, it.startOffset, it.length) }
    }.getOrDefault(false)

    /** [uno]: en un teléfono con poca memoria solo hay un modelo abierto a la vez. */
    @Synchronized fun foto(context: Context, pixeles: IntArray, uno: Boolean): ByteArray? {
        if (pixeles.size != LADO * LADO) return null
        if (uno) suelta(TEXTO)
        return if (abre(context, FOTO)) foto(pixeles) else null
    }

    @Synchronized fun texto(context: Context, frase: String, uno: Boolean): ByteArray? {
        if (uno) suelta(FOTO)
        return if (abre(context, TEXTO)) texto(frase) else null
    }

    @Synchronized fun suelta() { suelta(FOTO); suelta(TEXTO) }
}
