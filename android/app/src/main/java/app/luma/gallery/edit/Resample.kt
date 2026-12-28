package app.luma.gallery.edit

import app.luma.gallery.data.Motor

/**
 * «HD ×2» without AI: bicubic resampling (Keys' kernel, a = -0.5, the usual «Catmull–Rom» one) in two passes, then an
 * unsharp mask of radius 1 to bring back the edges. It does not invent detail. The Rust engine does it (`motor/src/ampliar.rs`).
 */
object Resample {
    /** [pixels] ([w]×[h]) at [nw]×[nh], sharpened by [amount]; 0 leaves it as resized. */
    fun upscale(pixels: IntArray, w: Int, h: Int, nw: Int, nh: Int, amount: Float = 0.6f): IntArray =
        checkNotNull(Motor.enlarge(pixels, w, h, nw, nh, amount)) { "The engine could not enlarge ${w}x$h to ${nw}x$nh." }
}
