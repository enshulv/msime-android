package app.msime.android.data.backup

import android.content.Context
import app.msime.android.data.statistics.CarriedOver
import app.msime.android.data.statistics.CharCounts
import app.msime.android.data.statistics.DayStats
import app.msime.android.data.statistics.HourStats
import app.msime.android.data.statistics.Snapshot
import app.msime.android.data.statistics.StatisticsStore
import java.time.LocalDate
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StatisticsBackupTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val store by lazy { StatisticsStore(context) }
    private val port by lazy { StatisticsBackup(store) }

    private val day = LocalDate.of(2026, 3, 1)
    private val sample = Snapshot(
        days = listOf(DayStats(day, CharCounts(1, 2, 3, 4, 5), 600, 7, 8, 9)),
        hours = listOf(HourStats(day, 23, 15, 600)),
        carriedOver = CarriedOver(100, 200)
    )

    @Test
    fun nothingRecordedMeansNothingToWrite() {
        assertEquals(null, port.export())
        assertTrue(store.replace(Snapshot()))
        assertEquals(null, port.export())
    }

    @Test
    fun dailyHourlyAndCarriedOverRowsSurviveARoundTrip() {
        assertTrue(store.replace(sample))
        val text = port.export()!!
        assertTrue(store.clear())
        assertTrue(port.replace(text))
        assertEquals(sample, store.read())
    }

    @Test
    fun restoringReplacesTheWholeRecord() {
        assertTrue(store.replace(sample))
        val text = port.export()!!
        val other = Snapshot(days = listOf(DayStats(day.plusDays(1), CharCounts(chinese = 1), 1, 1, 1, 1)))
        assertTrue(store.replace(other))
        assertTrue(port.replace(text))
        assertEquals(sample, store.read())
    }

    @Test
    fun aMalformedFileLeavesTheRecordAlone() {
        assertTrue(store.replace(sample))
        val good = JSONObject(port.export()!!)
        fun broken(change: (JSONObject) -> Unit) = JSONObject(good.toString()).also(change).toString()
        val bad = listOf(
            "nonsense",
            "[]",
            broken { it.getJSONArray("days").getJSONObject(0).put("date", "yesterday") },
            broken { it.getJSONArray("days").getJSONObject(0).remove("chinese") },
            broken { it.getJSONArray("days").getJSONObject(0).put("key_presses", -1) },
            broken { it.getJSONArray("hours").getJSONObject(0).put("hour", 24) },
            broken { it.getJSONArray("days").put(it.getJSONArray("days").getJSONObject(0)) }
        )
        for (text in bad) assertFalse(text, port.replace(text))
        assertEquals(sample, store.read())
    }
}
