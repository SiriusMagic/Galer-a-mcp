package app.luma.gallery.data

/** How one picture gives way to the next. KEN_BURNS also zooms slowly while it is on screen. */
enum class Transition { FADE, SLIDE, KEN_BURNS }

/** The look around the photos: black, white with a thin margin, or film (black bands and the date of each photo). */
enum class SlideTheme { CLASSIC, LIGHT, FILM }

/** The shape of the show on screen: whole screen, 16:9, 9:16 or 1:1 (the rest of the screen stays dark). */
enum class SlideAspect(val w: Int, val h: Int) { FULL(0, 0), WIDE(16, 9), TALL(9, 16), SQUARE(1, 1) }

/** «Presentación»: the photos (videos are skipped), seconds each, the transition, the theme and the shape. */
data class SlideshowPlan(val items: List<Media>, val seconds: Int = 3, val transition: Transition = Transition.KEN_BURNS, val loop: Boolean = true,
    val theme: SlideTheme = SlideTheme.CLASSIC, val aspect: SlideAspect = SlideAspect.FULL)

/** Where the show is at a given moment: the picture, the next one and how far the change between them has gone. */
data class SlideFrame(val index: Int, val next: Int?, val progress: Float, val change: Float)

/** Pure rules of the presentation (tested). */
object Slideshow {
    const val MIN_SECONDS = 2
    const val MAX_SECONDS = 10
    /** The last part of each slide spent changing to the next one. */
    const val CHANGE_MS = 700L

    fun plan(media: List<Media>, seconds: Int = 3, transition: Transition = Transition.KEN_BURNS): SlideshowPlan =
        SlideshowPlan(media.filterNot { it.isVideo }, seconds.coerceIn(MIN_SECONDS, MAX_SECONDS), transition)

    /**
     * Where the show goes on a [width]×[height] screen: the biggest centred box of [aspect] (left, top, width, height).
     * FULL is the whole screen.
     */
    fun frame(aspect: SlideAspect, width: Float, height: Float): List<Float> {
        if (aspect == SlideAspect.FULL || width <= 0f || height <= 0f) return listOf(0f, 0f, width, height)
        val r = aspect.w.toFloat() / aspect.h
        val (w, h) = if (width / height > r) height * r to height else width to width / r
        return listOf((width - w) / 2, (height - h) / 2, w, h)
    }

    /** The margin a theme leaves around each photo, as a share of the frame's shorter side. */
    fun margin(theme: SlideTheme) = when (theme) { SlideTheme.CLASSIC -> 0f; SlideTheme.LIGHT -> 0.04f; SlideTheme.FILM -> 0.08f }

    fun totalMs(plan: SlideshowPlan) = plan.items.size * plan.seconds * 1000L

    /** The frame at [elapsedMs]; null when a show that does not loop has ended (or there is nothing to show). */
    fun at(plan: SlideshowPlan, elapsedMs: Long): SlideFrame? {
        val n = plan.items.size
        if (n == 0) return null
        val slide = plan.seconds * 1000L
        if (!plan.loop && elapsedMs >= slide * n) return null
        val t = Math.floorMod(elapsedMs, slide * n)
        val index = (t / slide).toInt()
        val inside = t - index * slide
        val next = if (index + 1 < n) index + 1 else if (plan.loop && n > 1) 0 else null
        val change = if (next == null) 0f else ((inside - (slide - CHANGE_MS)).toFloat() / CHANGE_MS).coerceIn(0f, 1f)
        return SlideFrame(index, next, inside.toFloat() / slide, change)
    }

    /** Ken Burns: scale from 1 to 1.12 and a small drift whose direction changes from photo to photo. */
    fun kenBurns(index: Int, progress: Float): Triple<Float, Float, Float> {
        val scale = 1f + 0.12f * progress
        val dir = listOf(1f to 0f, -1f to 0f, 0f to 1f, 0f to -1f)[index % 4]
        return Triple(scale, dir.first * 0.04f * progress, dir.second * 0.04f * progress)
    }
}
