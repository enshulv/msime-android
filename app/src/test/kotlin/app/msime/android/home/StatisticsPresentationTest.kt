package app.msime.android.home

import app.msime.android.data.statistics.CharCounts
import app.msime.android.data.statistics.DayStats
import app.msime.android.data.statistics.HourStats
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN")
class StatisticsPresentationTest {
    private val resources get() = RuntimeEnvironment.getApplication().resources

    private val today = LocalDate.of(2026, 3, 31)

    private fun day(date: LocalDate, chars: Int) = DayStats(date, CharCounts(chinese = chars), 0, 0, 0, 0)

    @Test
    fun heatLevelsFallToTheLowerLevelOnABoundary() {
        val chars = listOf(0, 1, 25, 26, 50, 51, 75, 76, 100)
        assertEquals(listOf(0, 1, 1, 2, 2, 3, 3, 4, 4), chars.map { heatLevel(it, 100) })
        assertEquals(0, heatLevel(0, 0))
    }

    @Test
    fun theCalendarCoversTheLastTwelveMonthsEndingToday() {
        val cells = heatCalendar(listOf(day(today.minusYears(1), 900), day(today.minusDays(1), 10)), today)
        assertEquals(LocalDate.of(2025, 4, 1), cells.first().date)
        assertEquals(today, cells.last().date)
        assertEquals(365, cells.size)
        assertEquals(4, cells[cells.size - 2].level)
        assertEquals(10, cells[cells.size - 2].chars)
        assertEquals(0, cells.last().level)
    }

    @Test
    fun durations() {
        assertEquals("不足 1 分钟", formatDuration(resources, 59_999))
        assertEquals("1.0 分钟", formatDuration(resources, 60_000))
        assertEquals("9.5 分钟", formatDuration(resources, 570_000))
        assertEquals("10 分钟", formatDuration(resources, 600_000))
        assertEquals("59 分钟", formatDuration(resources, 3_599_999))
        assertEquals("1 小时 0 分", formatDuration(resources, 3_600_000))
        assertEquals("2 小时 5 分", formatDuration(resources, 7_500_000))
    }

    @Test
    fun theFirstChoiceRateShowsADashWithoutSelections() {
        assertEquals("–", formatRate(null))
        assertEquals("0%", formatRate(0.0))
        assertEquals("75%", formatRate(0.75))
    }

    @Test
    fun hoursCoverTheWholeOfTodayOnly() {
        val hours = hoursOf(
            listOf(HourStats(today, 0, 3, 0), HourStats(today, 23, 4, 0), HourStats(today.minusDays(1), 5, 9, 0)),
            today
        )
        assertEquals(24, hours.size)
        assertEquals(listOf(3L, 4L), listOf(hours[0], hours[23]))
        assertEquals(7L, hours.sum())
    }

    @Test
    fun recentDaysAreTheLastThirtyNewestFirst() {
        val days = listOf(day(today.minusDays(30), 1), day(today.minusDays(29), 2), day(today, 3))
        assertEquals(listOf(today, today.minusDays(29)), recentDays(days, today).map { it.date })
    }
}
