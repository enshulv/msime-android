package app.msime.android.upgrade

import android.content.Context
import app.msime.android.data.statistics.CharCounts
import app.msime.android.data.statistics.Increment
import app.msime.android.data.statistics.Retention
import app.msime.android.data.statistics.StatisticsStore
import app.msime.android.testing.permit
import java.time.LocalDate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class LegacyStatisticsTest {
    private val old = LegacyFixture()
    private val store = StatisticsStore(RuntimeEnvironment.getApplication())
    private val date = LocalDate.of(2026, 10, 1)

    @Before
    fun setUp() {
        store.clear()
    }

    @After
    fun tearDown() = old.delete()

    private fun statistics(body: String) {
        old.preferences("""{}""")
        old.write("typing-statistics.json", body)
    }

    private val hours = (0..23).joinToString(",", "[", "]") { if (it == 9) "100" else "0" }

    private fun usual() = statistics(
        """{"enabled":true,"retention":"90d","total":500,"days":{"2026-10-01":100},
        "dailyDetails":{"2026-10-01":{"characters":{"han":80,"punctuation":15,"emoji":5},"sources":{}}},
        "dailyActiveMs":{"2026-10-01":6000},"dailyHours":{"2026-10-01":$hours},
        "dailyKeys":{"2026-10-01":{"a":3,"b":4}}}"""
    )

    @Test
    fun daysHoursTotalsAndTheSwitchesComeOver() {
        usual()

        old.run()

        val snapshot = store.read()
        val day = snapshot.days.single()
        assertEquals(CharCounts(80, 0, 0, 15, 5), day.chars)
        assertEquals(6000L, day.activeMillis)
        assertEquals(7L, day.keyPresses)
        assertEquals(0L, day.selections)
        assertEquals(listOf(9 to 100L), snapshot.hours.map { it.hour to it.chars })
        assertEquals(400L, snapshot.carriedOver?.chars)
        assertEquals(true, old.settings.all["statistics.enabled"])
        assertEquals("90d", old.settings.all["statistics.retention"])
    }

    @Test
    fun whatWasCountedAfterTheUpgradeIsAddedToAndOnlyOnce() {
        store.add(permit, listOf(Increment(date, 9, CharCounts(chinese = 10))), Retention.values().first())
        store.carryOver(1, 2)
        usual()

        old.run()
        old.state.edit().clear().commit()
        old.run()

        val snapshot = store.read()
        assertEquals(90, snapshot.days.single().chars.chinese)
        assertEquals(110L, snapshot.hours.single().chars)
        assertEquals(401L, snapshot.carriedOver?.chars)
        assertEquals(2L, snapshot.carriedOver?.keyPresses)
    }
}
