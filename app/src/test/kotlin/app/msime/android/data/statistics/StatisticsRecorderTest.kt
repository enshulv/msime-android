package app.msime.android.data.statistics

import android.text.InputType
import app.msime.android.privacy.PrivacyGate
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.concurrent.Executor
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
class StatisticsRecorderTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val settings by lazy { SettingsStore(context) }
    private val store by lazy { StatisticsStore(context) }
    private val gate = PrivacyGate()
    private val kept = checkNotNull(gate.permit())
    private var allowed = true
        set(value) {
            field = value
            val variation = if (value) InputType.TYPE_TEXT_VARIATION_NORMAL else InputType.TYPE_TEXT_VARIATION_PASSWORD
            gate.onEditor(InputType.TYPE_CLASS_TEXT or variation, 0)
        }
    private var now = Instant.parse("2026-03-31T01:00:00Z")
    private var zone = ZoneId.of("Asia/Shanghai")
    private val queued = ArrayDeque<Runnable>()
    private var immediately = true
    private val timers = mutableListOf<Pair<Long, () -> Unit>>()
    private val recorder by lazy {
        StatisticsRecorder(
            store,
            settings,
            Executor { if (immediately) it.run() else queued.add(it) },
            { ZonedDateTime.ofInstant(now, zone) },
            { millis, action -> timers.add(millis to action) }
        )
    }
    private val today = LocalDate.of(2026, 3, 31)

    private fun enable(on: Boolean = true) = settings.setBool(SettingKeys.StatisticsEnabled.STORAGE, on)

    private fun later(seconds: Long) {
        now = now.plusSeconds(seconds)
    }

    private fun committed(text: String) {
        recorder.committed(kept, text)
    }

    private fun letterKey() {
        recorder.letterKey(kept)
    }

    private fun selected(index: Int) {
        recorder.selected(kept, index)
    }

    private fun recordEverything() {
        committed("你好")
        letterKey()
        selected(0)
        recorder.flush()
    }

    @Test
    fun aFreshInstallRecordsNothingAndCreatesNoDatabase() {
        recordEverything()
        assertFalse(context.getDatabasePath("statistics.db").exists())
    }

    @Test
    fun sensitiveFieldsRecordNothing() {
        enable()
        allowed = false
        recordEverything()
        assertFalse(context.getDatabasePath("statistics.db").exists())
    }

    @Test
    fun countsTimeKeysAndSelectionsLandInTheLocalDayAndHour() {
        enable()
        committed("你好")
        later(4)
        committed("a。")
        letterKey()
        letterKey()
        selected(0)
        selected(3)
        recorder.flush()
        val snapshot = store.read()
        assertEquals(listOf(DayStats(today, CharCounts(2, 1, 0, 1, 0), 4_000, 2, 1, 2)), snapshot.days)
        assertEquals(listOf(HourStats(today, 9, 4, 4_000)), snapshot.hours)
    }

    @Test
    fun theIntervalBelongsToTheLaterCommitAndOldRowsKeepTheirZone() {
        enable()
        now = Instant.parse("2026-03-31T15:59:58Z")
        committed("一")
        later(5)
        committed("二")
        recorder.flush()
        assertEquals(
            listOf(HourStats(today, 23, 1, 0), HourStats(today.plusDays(1), 0, 1, 5_000)),
            store.read().hours
        )
        zone = ZoneId.of("Europe/London")
        later(1)
        committed("三")
        recorder.flush()
        assertEquals(
            listOf(
                HourStats(today, 17, 1, 1_000),
                HourStats(today, 23, 1, 0),
                HourStats(today.plusDays(1), 0, 1, 5_000)
            ),
            store.read().hours
        )
    }

    @Test
    fun theSwitchTakesEffectFromTheNextEvent() {
        committed("一")
        enable()
        committed("二二")
        enable(false)
        committed("三")
        recorder.flush()
        assertEquals(2, store.read().days.single().chars.total)
    }

    @Test
    fun theEventIsStampedWhenItHappensAndWrittenInTheBackground() {
        enable()
        immediately = false
        committed("一")
        recorder.flush()
        assertFalse(context.getDatabasePath("statistics.db").exists())
        later(86_400)
        allowed = false
        queued.removeFirst().run()
        assertEquals(today, store.read().days.single().date)
    }

    @Test
    fun theRetentionSettingAppliesToWrites() {
        enable()
        committed("一")
        settings.setString(SettingKeys.StatisticsRetention.STORAGE, "30d")
        later(86_400 * 40)
        committed("二")
        recorder.flush()
        assertEquals(1, store.read().days.size)
    }

    @Test
    fun anUpgradeWithCountsKeepsRecordingAndCarriesTheCountsOver() {
        settings.raw().edit().putInt("stats_chars", 12).putInt("stats_keys", 30).putLong("stats_ms", 9_000).commit()
        carryOverLegacyCounts(settings, store)
        assertTrue(settings.getBool(SettingKeys.StatisticsEnabled.STORAGE, false))
        assertEquals(Snapshot(carriedOver = CarriedOver(12, 30)), store.read())
        assertFalse(settings.raw().contains("stats_chars"))
        assertFalse(settings.raw().contains("stats_keys"))
        assertFalse(settings.raw().contains("stats_ms"))
        carryOverLegacyCounts(settings, store)
        assertEquals(CarriedOver(12, 30), store.read().carriedOver)
    }

    @Test
    fun onlyKeyboardTimeStillTurnsStatisticsOnButCarriesNothing() {
        settings.raw().edit().putLong("stats_ms", 9_000).commit()
        carryOverLegacyCounts(settings, store)
        assertTrue(settings.getBool(SettingKeys.StatisticsEnabled.STORAGE, false))
        assertFalse(context.getDatabasePath("statistics.db").exists())
        assertFalse(settings.raw().contains("stats_ms"))
    }

    @Test
    fun aFreshInstallStaysOffAndAChosenSwitchIsKept() {
        carryOverLegacyCounts(settings, store)
        assertFalse(settings.getBool(SettingKeys.StatisticsEnabled.STORAGE, false))
        enable(false)
        settings.raw().edit().putInt("stats_chars", 3).commit()
        carryOverLegacyCounts(settings, store)
        assertFalse(settings.getBool(SettingKeys.StatisticsEnabled.STORAGE, true))
        assertEquals(CarriedOver(3, 0), store.read().carriedOver)
    }

    @Test
    fun countsThatCannotBeCarriedOverStayWhereTheyAre() {
        context.getDatabasePath("statistics.db").mkdirs()
        settings.raw().edit().putInt("stats_chars", 3).commit()
        carryOverLegacyCounts(settings, store)
        assertEquals(3, settings.statChars())
    }

    @Test
    fun severalWordsAreWrittenTogether() {
        enable()
        immediately = false
        repeat(5) { letterKey() }
        selected(0)
        committed("你好")
        committed("世界")
        assertEquals(0, queued.size)
        assertFalse(context.getDatabasePath("statistics.db").exists())
        recorder.flush()
        assertEquals(1, queued.size)
        queued.removeFirst().run()
        val day = store.read().days.single()
        assertEquals(listOf(5L, 1L, 1L), listOf(day.keyPresses, day.firstChoices, day.selections))
        assertEquals(4, day.chars.total)
    }

    @Test
    fun enoughEventsAreWrittenWithoutWaiting() {
        enable()
        repeat(99) { committed("字") }
        assertFalse(context.getDatabasePath("statistics.db").exists())
        committed("字")
        assertEquals(100, store.read().days.single().chars.total)
    }

    @Test
    fun whatIsHeldIsWrittenAfterHalfAMinute() {
        enable()
        committed("一")
        committed("二")
        val (millis, due) = timers.single()
        assertEquals(30_000L, millis)
        due()
        assertEquals(2, store.read().days.single().chars.total)
        committed("三")
        assertEquals(2, timers.size)
    }

    @Test
    fun keysHeldBackStayInTheHourTheyWerePressed() {
        enable()
        letterKey()
        later(3_600)
        letterKey()
        recorder.flush()
        assertEquals(2, store.read().days.single().keyPresses)
        later(86_400)
        letterKey()
        recorder.flush()
        assertEquals(listOf(2L, 1L), store.read().days.map { it.keyPresses })
    }

    @Test
    fun keysPressedWhileOnAreWrittenAfterTheSwitchGoesOff() {
        enable()
        letterKey()
        enable(false)
        committed("字")
        recorder.flush()
        val day = store.read().days.single()
        assertEquals(1, day.keyPresses)
        assertEquals(0, day.chars.total)
    }
}
