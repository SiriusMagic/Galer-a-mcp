package app.luma.gallery.data

import java.nio.ByteBuffer

/**
 * The Rust engine (`android/motor`): what a photo looks like in 128 bytes, which ones look alike, the BLAKE3 of a file, and which
 * photos are closest to a phrase.
 * It opens nothing: Kotlin gives it Android's thumbnail or a file already open. null when it could not.
 */
internal object Motor {
    init { System.loadLibrary("luma_motor") }

    @JvmStatic private external fun huella(pixeles: IntArray, ancho: Int, alto: Int): ByteArray?
    @JvmStatic private external fun contenido(fd: Int, tope: Long): ByteArray?
    @JvmStatic private external fun cercania(frase: ByteArray, fotos: ByteArray): FloatArray?
    @JvmStatic private external fun parecidas(huellas: ByteArray, ms: LongArray, capturas: ByteArray): IntArray?

    /** Size of a print, in bytes. */
    const val PRINT = 128
    /** Size of a file's hash, in bytes. */
    const val HASH = 32

    /** The print of a thumbnail (ARGB pixels, row by row). */
    fun print(pixels: IntArray, width: Int, height: Int): ByteArray? = huella(pixels, width, height)

    /** BLAKE3 of the first [limit] bytes of an open file (it stays open), and how many there were. */
    fun hash(fd: Int, limit: Long = Long.MAX_VALUE): Pair<ByteArray, Long>? =
        contenido(fd, limit)?.let { it.copyOf(HASH) to ByteBuffer.wrap(it, HASH, 8).long }

    /** How close each photo ([Sight.LOOK] numbers each, one after another) is to the phrase: 1 is the same direction. */
    fun near(phrase: ByteArray, photos: ByteArray): FloatArray? = cercania(phrase, photos)

    /** For each photo, the index of the one at the centre of its group, or -1 when nothing looks like it. */
    fun alike(prints: List<ByteArray>, takenAt: LongArray, screenshots: BooleanArray): IntArray? {
        val all = ByteArray(prints.size * PRINT)
        prints.forEachIndexed { i, p -> p.copyInto(all, i * PRINT) }
        return parecidas(all, takenAt, ByteArray(screenshots.size) { if (screenshots[it]) 1 else 0 })
    }
}
