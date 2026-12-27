package app.msime.android.data.statistics

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StatisticsSummaryTest {
    private val today = LocalDate.of(2026, 5, 6)

    private fun day(
        dayOfMonth: Int,
        chinese: Int = 1,
        latin: Int = 0,
        digit: Int = 0,
        active: Long = 0,
        firstChoices: Long = 0,
        selections: Long = 0
    ) = DayStats(
        LocalDate.of(2026, 5, dayOfMonth),
        CharCounts(chinese = chinese, latin = latin, digit = digit),
        active,
        0,
        firstChoices,
        selections
    )

    private fun summary(vararg days: DayStats) = summarize(days.toList(), today)

    @Test
    fun speedCountsAtLeastOneMinute() {
        assertEquals(81.0, summary(day(6, chinese = 81, active = 1_900)).todaySpeed, 0.001)
        assertEquals(60.0, summary(day(6, chinese = 100, latin = 20, digit = 50, active = 120_000)).todaySpeed, 0.001)
        assertEquals(0.0, summary(day(6, chinese = 81)).todaySpeed, 0.001)
    }

    @Test
    fun averageSpeedIsAllLettersOverAllActiveTime() {
        val result = summary(day(5, chinese = 100, active = 60_000), day(6, chinese = 20, active = 180_000))
        assertEquals(30.0, result.averageSpeed, 0.001)
    }

    @Test
    fun theFastestDayNeedsAFullMinuteAndTiesGoToTheEarliest() {
        val result = summary(
            day(1, chinese = 500, active = 59_999),
            day(2, chinese = 90, active = 60_000),
            day(3, chinese = 180, active = 120_000),
            day(4, chinese = 50, active = 60_000)
        )
        assertEquals(LocalDate.of(2026, 5, 2), result.fastest?.date)
        assertEquals(90.0, result.fastest!!.speed, 0.001)
        assertNull(summary(day(6, chinese = 500, active = 59_999)).fastest)
    }

    @Test
    fun thePeakDayIsTheLargestAndTiesGoToTheEarliest() {
        val result = summary(day(3, chinese = 4, digit = 5), day(2, chinese = 9), day(4, chinese = 2))
        assertEquals(LocalDate.of(2026, 5, 2), result.peak?.date)
        assertEquals(9, result.peak?.chars)
        assertNull(summary().peak)
    }

    @Test
    fun totalsAndTheDailyAverageSkipDaysWithNothingTyped() {
        val result = summary(
            day(1, chinese = 10),
            day(3, chinese = 5),
            day(4, chinese = 0, selections = 7),
            day(6, chinese = 3)
        )
        assertEquals(3, result.today.total)
        assertEquals(18L, result.total.total.toLong())
        assertEquals(3, result.recordedDays)
        assertEquals(6.0, result.dailyAverage, 0.001)
    }

    @Test
    fun streaksFromTheExamples() {
        val broken = summary(day(1), day(2), day(3), day(5))
        assertEquals(1, broken.currentStreak)
        assertEquals(3, broken.longestStreak)
        assertEquals(2, summary(day(4), day(5)).currentStreak)
        assertEquals(3, summary(day(4), day(5), day(6)).currentStreak)
        assertEquals(0, summary(day(3), day(4)).currentStreak)
        assertEquals(0, summary().longestStreak)
    }

    @Test
    fun activeTimeAloneMakesADayCountAndSelectionsAloneDoNot() {
        assertEquals(1, summary(day(6, chinese = 0, active = 1)).recordedDays)
        assertEquals(0, summary(day(6, chinese = 0, firstChoices = 1, selections = 1)).recordedDays)
    }

    @Test
    fun theFirstChoiceRateHasNoValueWithoutSelections() {
        assertNull(summary(day(6)).firstChoiceRate)
        val result = summary(day(5, firstChoices = 1, selections = 1), day(6, firstChoices = 2, selections = 3))
        assertEquals(0.75, result.firstChoiceRate!!, 0.001)
        assertEquals(0.0, summary(day(6, selections = 2)).firstChoiceRate!!, 0.001)
    }
}
