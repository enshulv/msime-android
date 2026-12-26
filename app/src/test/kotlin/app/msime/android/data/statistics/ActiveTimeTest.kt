package app.msime.android.data.statistics

import org.junit.Assert.assertEquals
import org.junit.Test

class ActiveTimeTest {
    private fun total(vararg seconds: Long): Long {
        var previous: Long? = null
        return seconds.sumOf { second ->
            activeMillis(previous, second * 1000).also { previous = second * 1000 }
        }
    }

    @Test
    fun theExamplesInTheSpecification() {
        assertEquals(9_000, total(0, 3, 9))
        assertEquals(10_000, total(0, 10))
        assertEquals(0, total(0, 11))
        assertEquals(7_000, total(0, 5, 60, 62))
    }

    @Test
    fun theFirstCommitAndAClockSetBackAddNothing() {
        assertEquals(0, activeMillis(null, 5_000))
        assertEquals(0, activeMillis(5_000, 4_000))
        assertEquals(10_000, activeMillis(0, 10_000))
        assertEquals(0, activeMillis(0, 10_001))
    }
}
