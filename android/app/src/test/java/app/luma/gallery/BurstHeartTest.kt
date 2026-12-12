package app.luma.gallery

import app.luma.gallery.ui.components.FloatingHeart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** El estallido del corazón de Favorito: diez corazoncitos que suben, caen un poco y se apagan. */
class BurstHeartTest {
    @Test fun theHeartsFlyUpAndFade() {
        val hearts = FloatingHeart.burst(Random(7))
        assertEquals(10, hearts.size)
        assertTrue(hearts.all { it.vy < 0 })
        val one = hearts.first()
        val steps = generateSequence { one.step() }.takeWhile { it }.count()
        assertEquals(one.maxAge - 1, steps)
        assertTrue(one.alpha in 0f..0.1f)
    }
}
