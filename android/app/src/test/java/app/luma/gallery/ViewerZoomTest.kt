package app.luma.gallery

import app.luma.gallery.data.ViewerZoom
import org.junit.Assert.assertEquals
import org.junit.Test

/** Zoom y giro del visor: límites, doble toque, giro a 90°, que la foto girada quepa y hasta dónde se arrastra. */
class ViewerZoomTest {
    @Test fun zoomStaysBetweenOneAndMax() {
        assertEquals(1f, ViewerZoom.clampZoom(0.3f), 0f)
        assertEquals(ViewerZoom.MAX, ViewerZoom.clampZoom(40f), 0f)
        assertEquals(2f, ViewerZoom.clampZoom(2f), 0f)
    }

    @Test fun doubleTapTogglesBetweenZoomedAndFit() {
        assertEquals(ViewerZoom.DOUBLE_TAP, ViewerZoom.doubleTap(1f), 0f)
        assertEquals(1f, ViewerZoom.doubleTap(2.5f), 0f)
    }

    @Test fun rotationSnapsToTheNearestRightAngle() {
        assertEquals(0f, ViewerZoom.snapRotation(30f), 0f)
        assertEquals(90f, ViewerZoom.snapRotation(50f), 0f)
        assertEquals(-90f, ViewerZoom.snapRotation(-70f), 0f)
        assertEquals(180f, ViewerZoom.snapRotation(200f), 0f)
    }

    @Test fun fitSizeKeepsTheAspectInsideTheBox() {
        val (w, h) = ViewerZoom.fitSize(4000f, 3000f, 1000f, 2000f)
        assertEquals(1000f, w, 0.01f); assertEquals(750f, h, 0.01f)
        assertEquals(500f to 800f, ViewerZoom.fitSize(0f, 0f, 500f, 800f))
    }

    @Test fun aLandscapePhotoRotatedNinetyShrinksToFit() {
        // Foto horizontal 1000×750 en caja 1000×2000: girada 90° ocupa 750×1000 y cabe sin encoger.
        assertEquals(1f, ViewerZoom.fit(1000f, 750f, 1000f, 2000f, 90f), 0.001f)
        // En una caja 600×2000 la foto girada (750 de ancho) tiene que encogerse a 0.8.
        assertEquals(0.8f, ViewerZoom.fit(1000f, 750f, 600f, 2000f, 90f), 0.001f)
        assertEquals(0.6f, ViewerZoom.fit(1000f, 750f, 600f, 2000f, 0f), 0.001f)
    }

    @Test fun panIsZeroWhenItFitsAndGrowsWithZoom() {
        assertEquals(0f to 0f, ViewerZoom.maxPan(1000f, 750f, 1000f, 2000f, 0f, 1f))
        val (x, y) = ViewerZoom.maxPan(1000f, 750f, 1000f, 2000f, 0f, 4f)
        assertEquals(1500f, x, 0.01f)
        assertEquals(500f, y, 0.01f)
    }
}
