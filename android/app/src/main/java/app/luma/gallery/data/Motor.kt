package app.luma.gallery.data

import java.nio.ByteBuffer

/**
 * The Rust engine (`android/motor`): what a photo looks like in 128 bytes, which ones look alike, the BLAKE3 of a file, and which
 * photos are closest to a phrase; it enlarges and blurs in the editor; and it seals and opens what is in the vault ([Vault]).
 * It opens nothing: Kotlin gives it Android's thumbnail or a file already open. null when it could not.
 */
internal object Motor {
    init { System.loadLibrary("luma_motor") }

    @JvmStatic private external fun huella(pixeles: IntArray, ancho: Int, alto: Int): ByteArray?
    @JvmStatic private external fun contenido(fd: Int, tope: Long): ByteArray?
    @JvmStatic private external fun cercania(frase: ByteArray, fotos: ByteArray): FloatArray?
    @JvmStatic private external fun parecidas(huellas: ByteArray, ms: LongArray, capturas: ByteArray): IntArray?

    @JvmStatic private external fun amplia(pixeles: IntArray, ancho: Int, alto: Int, nw: Int, nh: Int, cuanto: Float): IntArray?
    @JvmStatic private external fun desenfoca(pixeles: IntArray, ancho: Int, alto: Int, radio: Int): IntArray?

    // The vault: a 16-byte seed opens; the 32-byte public key that comes from it only seals. Files are given open; -1 or null: it failed.
    @JvmStatic external fun sella(de: Int, a: Int, publica: ByteArray): Long
    @JvmStatic external fun abre(de: Int, a: Int, semilla: ByteArray): Long
    @JvmStatic external fun sellaBytes(claro: ByteArray, publica: ByteArray): ByteArray?
    @JvmStatic external fun abreBytes(cerrado: ByteArray, semilla: ByteArray): ByteArray?
    @JvmStatic external fun publica(semilla: ByteArray): ByteArray?
    @JvmStatic external fun codigo(semilla: ByteArray): ByteArray?
    @JvmStatic external fun semilla(codigo: ByteArray): ByteArray?

    /** Size of a print, in bytes. */
    const val PRINT = 128
    /** Size of a file's hash, in bytes. */
    const val HASH = 32

    /** The print of a thumbnail (ARGB pixels, row by row). */
    fun print(pixels: IntArray, width: Int, height: Int): ByteArray? = huella(pixels, width, height)

    /** «HD»: the picture (ARGB pixels) at [nw]×[nh], its edges sharpened by [amount]. */
    fun enlarge(pixels: IntArray, w: Int, h: Int, nw: Int, nh: Int, amount: Float): IntArray? = amplia(pixels, w, h, nw, nh, amount)

    /** The picture blurred with radius [r] (three box passes); alpha is kept. */
    fun blur(pixels: IntArray, w: Int, h: Int, r: Int): IntArray? = desenfoca(pixels, w, h, r)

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
