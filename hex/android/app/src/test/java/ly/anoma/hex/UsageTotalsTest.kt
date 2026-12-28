package ly.anoma.hex

import org.junit.Assert.*
import org.junit.Test

class UsageTotalsTest {
    @Test fun noSpeedUntilEnoughActiveTyping() {
        var stats = UsageTotals()
        repeat(24) { stats = stats.interval(300) }
        assertNull(stats.speed)
        assertEquals(stats, stats.interval(5001))
        assertEquals(stats, stats.interval(0))
        assertEquals(stats, stats.interval(-1))
        assertEquals(40.0, stats.interval(300).speed!!, 0.001)
    }

    @Test fun savingsAreEstimatedAndNeverNegative() {
        val voice = UsageTotals().dictated(35, 20000)
        assertEquals(40000L, voice.savedMs)
        assertEquals(voice, voice.dictated(0, 400))
        assertEquals(voice, voice.dictated(4, 0))
        val measured = UsageTotals(50, 10000).dictated(60, 25000)
        assertEquals(35000L, measured.savedMs)
        assertEquals(0L, measured.dictated(1, 90000).savedMs)
        assertEquals(60L, measured.words)
    }
}
