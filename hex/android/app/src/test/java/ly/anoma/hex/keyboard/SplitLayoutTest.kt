package ly.anoma.hex.keyboard

import org.junit.Assert.*
import org.junit.Test

class SplitLayoutTest {
    @Test fun portraitLandscapeAndWidthFallbacks() {
        assertEquals(0, SplitLayout.gap(1080, 3f, true, false, true, true))
        assertEquals(0, SplitLayout.gap(640, 1f, false, false, true, true))
        assertEquals(0, SplitLayout.gap(800, 1f, false, true, true, false))
        assertEquals(0, SplitLayout.gap(800, 1f, true, true, false, true))
        assertEquals(160, SplitLayout.gap(800, 1f, false, true, false, true))
        assertEquals(120, SplitLayout.gap(960, 2f, true, false, true, false))
        assertEquals(600, SplitLayout.gap(1280, 1f, true, true, true, true))
    }

    @Test fun evenOddAndStaggeredRowsHaveAnUntappableCenter() {
        for (count in 7..13) {
            val cells = maxOf(10,count)
            val offset = (cells-count)/2f
            val keys = List(count) { SplitLayout.Cell(it + offset, it + offset + 1) }
            for (gap in listOf(0, 161)) {
                val bounds = SplitLayout.bounds(keys, cells.toFloat(), 801, 2f, 5f, gap)
                assertEquals(0, bounds.first().left)
                assertEquals(801, bounds.last().right)
                assertTrue(bounds.all { it.left <= it.capLeft && it.right >= it.capRight && it.capRight > it.capLeft })
                assertEquals(801-gap, bounds.sumOf { it.right-it.left })
                if (gap > 0) assertTrue(bounds.none { it.left < 481 && it.right > 320 })
            }
        }
    }

    @Test fun normalBottomRowHasTwoSeparateSpaceTargets() {
        val edges = listOf(0f,1.5f,2.5f,3.5f,5f,7.5f,8.5f,10f)
        val bounds = SplitLayout.bounds(edges.zipWithNext { a, b -> SplitLayout.Cell(a,b) },10f,800,2f,4f,160)
        assertEquals(320, bounds[3].right)
        assertEquals(480, bounds[4].left)
    }
}
