package app.msime.android.data.statistics

import android.database.sqlite.SQLiteDatabase
import app.msime.android.privacy.RecordPermit
import app.msime.android.testing.permit
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29])
class StatisticsStoreTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val store by lazy { StatisticsStore(context) }
    private val file get() = context.getDatabasePath("statistics.db")
    private val today = LocalDate.of(2026, 3, 31)

    private fun increment(date: LocalDate, chinese: Int = 1, hour: Int = 9) =
        Increment(date, hour, CharCounts(chinese = chinese))

    private fun StatisticsStore.add(permit: RecordPermit, increment: Increment, retention: Retention) =
        add(permit, listOf(increment), retention)

    private fun dates() = store.read().days.map { it.date }

    private fun sql(statement: String) {
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE).use { it.execSQL(statement) }
    }

    @Test
    fun readingBeforeAnythingWasWrittenCreatesNoDatabase() {
        assertEquals(Snapshot(), store.read())
        assertTrue(store.clear())
        assertFalse(file.exists())
    }

    @Test
    fun incrementsAccumulatePerDayAndPerHour() {
        store.add(
            permit,
            Increment(today, 9, CharCounts(chinese = 2, latin = 1), activeMillis = 500),
            Retention.FOREVER
        )
        store.add(
            permit,
            Increment(today, 9, CharCounts(digit = 3, punctuation = 4, other = 5), keys = 2),
            Retention.FOREVER
        )
        store.add(permit, Increment(today, 23, activeMillis = 100, firstChoices = 1, selections = 2), Retention.FOREVER)
        val snapshot = store.read()
        assertEquals(listOf(DayStats(today, CharCounts(2, 1, 3, 4, 5), 600, 2, 1, 2)), snapshot.days)
        assertEquals(listOf(HourStats(today, 9, 15, 500), HourStats(today, 23, 0, 100)), snapshot.hours)
    }

    @Test
    fun oldDaysAndTheirHoursGoWithTheFirstWriteOfADay() {
        for (date in listOf(LocalDate.of(2026, 3, 1), LocalDate.of(2026, 3, 2))) {
            store.add(permit, increment(date), Retention.FOREVER)
        }
        store.add(permit, increment(today), Retention.DAYS_30)
        assertEquals(listOf(LocalDate.of(2026, 3, 2), today), dates())
        assertEquals(listOf(LocalDate.of(2026, 3, 2), today), store.read().hours.map { it.date })
    }

    @Test
    fun aPolicyChangedAfterTodaysCleanupWaitsForTomorrow() {
        val old = LocalDate.of(2025, 1, 1)
        store.add(permit, increment(old), Retention.FOREVER)
        store.add(permit, increment(today), Retention.FOREVER)
        store.add(permit, increment(today), Retention.DAYS_30)
        assertEquals(listOf(old, today), dates())
        store.add(permit, increment(today.plusDays(1)), Retention.DAYS_30)
        assertEquals(listOf(today, today.plusDays(1)), dates())
    }

    @Test
    fun aFailedCleanupKeepsTheWriteAndRunsAgain() {
        val old = LocalDate.of(2025, 1, 1)
        store.add(permit, increment(old), Retention.FOREVER)
        sql("CREATE TRIGGER refuse BEFORE DELETE ON day BEGIN SELECT RAISE(ABORT, 'refused'); END")
        assertTrue(store.add(permit, increment(today), Retention.DAYS_30))
        assertEquals(listOf(old, today), dates())
        assertEquals(2, store.read().hours.size)
        sql("DROP TRIGGER refuse")
        store.add(permit, increment(today), Retention.DAYS_30)
        assertEquals(listOf(today), dates())
    }

    @Test
    fun aDatabaseThatCannotOpenDropsTheEventAndTriesAgain() {
        file.parentFile!!.mkdirs()
        assertTrue(file.mkdirs())
        assertFalse(store.add(permit, increment(today), Retention.FOREVER))
        assertEquals(Snapshot(), store.read())
        assertFalse(store.carryOver(1, 1))
        assertTrue(file.delete())
        assertTrue(store.add(permit, increment(today), Retention.FOREVER))
        assertEquals(listOf(today), dates())
    }

    @Test
    fun aHalfWrittenEventLeavesNoTrace() {
        store.add(permit, increment(today), Retention.FOREVER)
        sql("CREATE TRIGGER refuse BEFORE UPDATE ON hour BEGIN SELECT RAISE(ABORT, 'refused'); END")
        assertFalse(store.add(permit, increment(today), Retention.FOREVER))
        assertEquals(1, store.read().days.single().chars.total)
    }

    @Test
    fun carryingOverTwiceDoesNotDoubleAndClearingRemovesEverything() {
        assertTrue(store.carryOver(40, 90))
        assertTrue(store.carryOver(40, 90))
        store.add(permit, increment(today), Retention.FOREVER)
        assertEquals(CarriedOver(40, 90), store.read().carriedOver)
        assertEquals(1, store.read().days.size)
        assertTrue(store.clear())
        assertEquals(Snapshot(), store.read())
    }

    @Test
    fun replacingRestoresExactlyWhatWasReadAndNothingElse() {
        store.carryOver(40, 90)
        store.add(permit, Increment(today, 9, CharCounts(1, 2, 3, 4, 5), 600, 7, 1, 2), Retention.FOREVER)
        val saved = store.read()
        store.add(permit, increment(today.plusDays(1)), Retention.FOREVER)
        assertTrue(store.replace(saved))
        assertEquals(saved, store.read())
        assertTrue(store.replace(Snapshot()))
        assertEquals(Snapshot(), store.read())
    }

    @Test
    fun theSchemaHoldsOnlyCountsAndTimeBuckets() {
        store.add(permit, increment(today), Retention.FOREVER)
        val columns = mutableListOf<String>()
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { database ->
            for (table in listOf("day", "hour", "carried_over", "cleanup")) {
                database.rawQuery("PRAGMA table_info($table)", null).use {
                    while (it.moveToNext()) columns.add("$table.${it.getString(1)} ${it.getString(2)}")
                }
            }
        }
        assertEquals(
            listOf(
                "day.date TEXT", "day.chinese INTEGER", "day.latin INTEGER", "day.digit INTEGER",
                "day.punctuation INTEGER", "day.other INTEGER", "day.active_ms INTEGER", "day.key_presses INTEGER",
                "day.first_choices INTEGER", "day.selections INTEGER", "hour.date TEXT", "hour.hour INTEGER",
                "hour.chars INTEGER", "hour.active_ms INTEGER", "carried_over.id INTEGER",
                "carried_over.chars INTEGER", "carried_over.key_presses INTEGER", "cleanup.id INTEGER",
                "cleanup.date TEXT"
            ),
            columns
        )
    }
}
