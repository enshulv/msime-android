package app.msime.android.engine

import android.icu.util.Calendar
import android.icu.util.ChineseCalendar
import android.icu.util.GregorianCalendar
import android.icu.util.TimeZone

object LunarDate {
    private const val STEMS = "甲乙丙丁戊己庚辛壬癸"
    private const val BRANCHES = "子丑寅卯辰巳午未申酉戌亥"
    private const val DIGITS = "一二三四五六七八九"
    private val MONTHS = listOf("正", "二", "三", "四", "五", "六", "七", "八", "九", "十", "十一", "十二")
    private const val NOON = 12
    private const val CYCLE = 60
    private const val LONGEST_MONTH = 30

    @JvmStatic
    fun text(year: Int, month: Int, day: Int): String {
        val solar = GregorianCalendar(TimeZone.GMT_ZONE)
        solar.clear()
        solar.set(year, month - 1, day, NOON, 0)
        val lunar = ChineseCalendar(TimeZone.GMT_ZONE)
        lunar.timeInMillis = solar.timeInMillis
        return format(
            cycleYear = lunar.get(Calendar.YEAR),
            month = lunar.get(Calendar.MONTH) + 1,
            leap = lunar.get(ChineseCalendar.IS_LEAP_MONTH) == 1,
            day = lunar.get(Calendar.DAY_OF_MONTH)
        )
    }

    fun format(cycleYear: Int, month: Int, leap: Boolean, day: Int): String {
        if (cycleYear !in 1..CYCLE || month !in 1..MONTHS.size || day !in 1..LONGEST_MONTH) return ""
        val year = "${STEMS[(cycleYear - 1) % STEMS.length]}${BRANCHES[(cycleYear - 1) % BRANCHES.length]}"
        val leapMark = if (leap) "闰" else ""
        return "${year}年$leapMark${MONTHS[month - 1]}月${number(day)}日"
    }

    private fun number(value: Int): String {
        val tens = value / 10
        val units = value % 10
        val head = when (tens) {
            0 -> ""
            1 -> "十"
            else -> "${DIGITS[tens - 1]}十"
        }
        return head + if (units == 0) "" else DIGITS[units - 1].toString()
    }
}
