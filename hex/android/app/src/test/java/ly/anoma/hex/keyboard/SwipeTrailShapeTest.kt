package ly.anoma.hex.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class SwipeTrailShapeTest {
    @Test fun jitterShorterThanTheMinimumStepIsIgnored() {
        assertFalse(SwipeTrailShape.farEnough(0f, 0f, 0.4f, 0.3f))
        assertTrue(SwipeTrailShape.farEnough(0f, 0f, 2f, 0f))
    }

    @Test fun aStraightStrokeStaysStraightAfterSmoothing() {
        val xs = floatArrayOf(0f, 10f, 20f, 30f)
        val ys = floatArrayOf(0f, 0f, 0f, 0f)
        val ox = FloatArray(64); val oy = FloatArray(64)
        val n = SwipeTrailShape.smooth(xs, ys, 0, 4, ox, oy)
        assertTrue(n >= 4)
        assertEquals(0f, ox[0], 0.01f)
        assertEquals(30f, ox[n - 1], 0.01f)
        for (i in 0 until n) assertEquals(0f, oy[i], 0.05f)
    }

    @Test fun aCornerIsRoundedWithoutLeavingTheStrokeFarBehind() {
        val xs = floatArrayOf(0f, 20f, 20f)
        val ys = floatArrayOf(0f, 0f, 20f)
        val ox = FloatArray(64); val oy = FloatArray(64)
        val n = SwipeTrailShape.smooth(xs, ys, 0, 3, ox, oy)
        assertTrue(n > 3)
        var farthest = 0.0
        for (i in 0 until n) {
            val d = minOf(
                hypot((ox[i] - 0f).toDouble(), (oy[i] - 0f).toDouble()),
                hypot((ox[i] - 20f).toDouble(), (oy[i] - 0f).toDouble()),
                hypot((ox[i] - 20f).toDouble(), (oy[i] - 20f).toDouble()),
            )
            farthest = maxOf(farthest, d)
        }
        assertTrue("smoothed corner drifted $farthest", farthest < 12.0)
        assertEquals(20f, ox[n - 1], 0.01f)
        assertEquals(20f, oy[n - 1], 0.01f)
    }

    @Test fun theTrailTapersAndFadesTowardTheTail() {
        assertTrue(SwipeTrailShape.widthAt(6f, 1f) > SwipeTrailShape.widthAt(6f, 0f))
        assertTrue(SwipeTrailShape.alphaAt(128, 1f, 1f) > SwipeTrailShape.alphaAt(128, 0f, 1f))
        assertEquals(0, SwipeTrailShape.alphaAt(128, 1f, 0f))
    }

    @Test fun ribbonNormalsStayPerpendicularOnAStraightStroke() {
        val xs = floatArrayOf(0f, 10f, 20f, 30f)
        val ys = floatArrayOf(4f, 4f, 4f, 4f)
        val nx = FloatArray(4); val ny = FloatArray(4)
        SwipeTrailShape.normals(xs, ys, 4, nx, ny)
        for (i in 0 until 4) {
            assertEquals(0f, nx[i], 0.02f)
            assertEquals(1f, kotlin.math.abs(ny[i]), 0.02f)
        }
    }
}
