package app.msime.android.engine

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LunarDateTest {
    @Test
    fun convertsASolarDateIncludingALeapMonth() {
        assertEquals("丙午年正月一日", LunarDate.text(2026, 2, 17))
        assertEquals("乙巳年闰六月一日", LunarDate.text(2025, 7, 25))
    }

    @Test
    fun namesYearByStemAndBranch() {
        assertEquals("甲辰年十一月二十五日", LunarDate.format(cycleYear = 41, month = 11, leap = false, day = 25))
        assertEquals("甲子年正月一日", LunarDate.format(cycleYear = 1, month = 1, leap = false, day = 1))
        assertEquals("癸亥年十二月三十日", LunarDate.format(cycleYear = 60, month = 12, leap = false, day = 30))
    }

    @Test
    fun marksLeapMonths() {
        assertEquals("乙巳年闰六月十日", LunarDate.format(cycleYear = 42, month = 6, leap = true, day = 10))
    }

    @Test
    fun givesNothingForValuesOutsideTheCalendar() {
        assertEquals("", LunarDate.format(cycleYear = 0, month = 1, leap = false, day = 1))
        assertEquals("", LunarDate.format(cycleYear = 1, month = 13, leap = false, day = 1))
        assertEquals("", LunarDate.format(cycleYear = 1, month = 1, leap = false, day = 31))
    }
}
