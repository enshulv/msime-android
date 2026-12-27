package app.msime.android.service

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.os.Looper
import android.text.InputType
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import app.msime.android.clipboard.ClipboardHistory
import app.msime.android.data.dataExecutor
import app.msime.android.data.statistics.CharCounts
import app.msime.android.data.statistics.DayStats
import app.msime.android.data.statistics.StatisticsStore
import app.msime.android.data.statisticsExecutor
import app.msime.android.editor.Editors
import app.msime.android.keyboard.KeyAction
import app.msime.android.panels.PanelTab
import app.msime.android.settings.ChineseScheme
import app.msime.android.settings.SettingsStore
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StatisticsWiringTest {
    private val password = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD

    @Before
    fun recordTheClipboard() = switchOn("utility.clipboard_history")

    private fun switchOn(vararg keys: String) {
        val editor = settingsPreferences().edit()
        keys.forEach { editor.putBoolean(it, true) }
        editor.commit()
    }

    private fun settle() {
        for (executor in listOf(statisticsExecutor, dataExecutor)) {
            val done = CountDownLatch(1)
            executor.execute { done.countDown() }
            check(done.await(10, TimeUnit.SECONDS))
        }
    }

    private fun written(): Boolean {
        settle()
        return application.getDatabasePath("statistics.db").exists()
    }

    private fun recorded(): DayStats {
        shadowOf(Looper.getMainLooper()).idleFor(30, TimeUnit.SECONDS)
        settle()
        return StatisticsStore(application).read().days.single()
    }

    private fun nothingRecorded() {
        shadowOf(Looper.getMainLooper()).idleFor(30, TimeUnit.SECONDS)
        settle()
        assertFalse(application.getDatabasePath("statistics.db").exists())
    }

    private fun log(): String {
        settle()
        val directory = File(application.noBackupFilesDir, "diagnostics")
        return directory.listFiles().orEmpty().joinToString("") { it.readText() }
    }

    @Test
    fun aSpaceThatAddsTheFirstZhuyinToneIsNotAPick() {
        switchOn("statistics.enabled")
        settingsPreferences().edit().putInt("chinese_scheme", ChineseScheme.ZHUYIN.stored).commit()
        val keyboard = ServiceHarness()
        "su3cl3g".forEach { keyboard.press(KeyAction.Zhuyin(it)) }
        keyboard.press(KeyAction.Space)
        val day = recorded()
        assertEquals(listOf(7L, 0L, 0L), listOf(day.keyPresses, day.firstChoices, day.selections))
    }

    @Test
    fun aCommittedWordCountsItsCharactersKeysAndSelection() {
        switchOn("statistics.enabled")
        val keyboard = ServiceHarness()
        keyboard.type("nihao")
        keyboard.press(KeyAction.Space)
        val day = recorded()
        assertEquals(CharCounts(chinese = 2), day.chars)
        assertEquals(listOf(5L, 1L, 1L), listOf(day.keyPresses, day.firstChoices, day.selections))
    }

    @Test
    fun tappingALaterCandidateIsASelectionButNotAFirstChoice() {
        switchOn("statistics.enabled")
        val keyboard = ServiceHarness()
        keyboard.type("shi")
        keyboard.keys.onCandidateSelected(1)
        val day = recorded()
        assertEquals(listOf(0L, 1L), listOf(day.firstChoices, day.selections))
        assertEquals(1, day.chars.chinese)
    }

    @Test
    fun bothMarksOfAPairAndTheWordBeforeThemCount() {
        switchOn("statistics.enabled")
        val keyboard = ServiceHarness(editor = Editors.direct())
        keyboard.type("nihao")
        keyboard.press(KeyAction.Punctuation('('))
        assertEquals(CharCounts(chinese = 2, punctuation = 2), recorded().chars)
    }

    @Test
    fun enterCountsTheWordItCommits() {
        switchOn("statistics.enabled")
        val keyboard = ServiceHarness()
        keyboard.type("nihao")
        keyboard.press(KeyAction.Enter)
        val day = recorded()
        assertEquals(CharCounts(chinese = 2), day.chars)
        assertEquals(0L, day.selections)
    }

    @Test
    fun pastingFromTheClipboardPanelCountsOnlyWhatWasBeingTyped() {
        switchOn("statistics.enabled")
        val keyboard = ServiceHarness()
        keyboard.type("nihao")
        keyboard.press(KeyAction.Symbols)
        keyboard.unified.show(PanelTab.CLIPBOARD)
        keyboard.unified.onEntryTap("粘贴的内容")
        assertEquals(CharCounts(chinese = 2), recorded().chars)
        assertEquals(listOf("你好粘贴的内容"), keyboard.committed)
    }

    @Test
    fun aPasswordFieldRecordsNothing() {
        switchOn("statistics.enabled", "general.diagnostic_log")
        val keyboard = ServiceHarness(password)
        keyboard.type("abc")
        nothingRecorded()
        assertFalse(log(), "input_started" in log())
    }

    @Test
    fun switchedOffNothingIsRecorded() {
        val keyboard = ServiceHarness()
        keyboard.type("nihao")
        keyboard.press(KeyAction.Space)
        nothingRecorded()
        assertEquals("", log())
    }

    @Test
    fun theDiagnosticLogNamesLifecycleEventsWithoutWhatWasTyped() {
        switchOn("general.diagnostic_log")
        val keyboard = ServiceHarness()
        keyboard.type("nihao")
        keyboard.press(KeyAction.Space)
        keyboard.service.onDestroy()
        val text = log()
        val events = listOf(
            "service_started",
            "dictionary_loaded duration_ms=",
            "input_started scheme=0",
            "service_stopped"
        )
        for (event in events) {
            assertTrue(text, event in text)
        }
        assertFalse(text, "nihao" in text || "你好" in text)
    }

    @Test
    fun countsFromAnEarlierVersionMoveOverWhenTheKeyboardStarts() {
        settingsPreferences().edit().putInt("stats_chars", 9).commit()
        ServiceHarness()
        settle()
        assertEquals(9L, StatisticsStore(application).read().carriedOver?.chars)
        assertTrue(settingsPreferences().getBoolean("statistics.enabled", false))
    }

    private fun ServiceHarness.hardware(vararg codes: Int) = codes.forEach {
        service.onKeyDown(it, KeyEvent(KeyEvent.ACTION_DOWN, it))
        service.onKeyUp(it, KeyEvent(KeyEvent.ACTION_UP, it))
    }

    private fun DayStats.keysAndChoices() = listOf(keyPresses, firstChoices, selections)

    private fun keyboardType(type: Int) = settingsPreferences().edit().putInt("keyboard_type", type).commit()

    private fun zhuyinScheme() =
        settingsPreferences().edit().putInt("chinese_scheme", ChineseScheme.ZHUYIN.stored).commit()

    @Test
    fun aHardwareKeyboardCountsItsLettersAndTheSpaceThatChooses() {
        switchOn("statistics.enabled")
        val keyboard = ServiceHarness()
        keyboard.hardware(
            KeyEvent.KEYCODE_N,
            KeyEvent.KEYCODE_I,
            KeyEvent.KEYCODE_H,
            KeyEvent.KEYCODE_A,
            KeyEvent.KEYCODE_O,
            KeyEvent.KEYCODE_SPACE
        )
        val day = recorded()
        assertEquals(CharCounts(chinese = 2), day.chars)
        assertEquals(listOf(5L, 1L, 1L), day.keysAndChoices())
    }

    @Test
    fun aHardwareDigitChoosesWithoutCountingAsAKey() {
        switchOn("statistics.enabled")
        val keyboard = ServiceHarness()
        keyboard.hardware(KeyEvent.KEYCODE_S, KeyEvent.KEYCODE_H, KeyEvent.KEYCODE_I, KeyEvent.KEYCODE_2)
        assertEquals(listOf(3L, 0L, 1L), recorded().keysAndChoices())
    }

    @Test
    fun theLetterGroupKeysOfTheNineKeyLayoutCount() {
        switchOn("statistics.enabled")
        keyboardType(SettingsStore.KEYBOARD_9)
        val keyboard = ServiceHarness()
        "64426".forEach { keyboard.press(KeyAction.Digit(it)) }
        keyboard.press(KeyAction.Digit('0'))
        assertEquals(listOf(5L, 1L, 1L), recorded().keysAndChoices())
    }

    @Test
    fun softBopomofoKeysCount() {
        switchOn("statistics.enabled")
        zhuyinScheme()
        val keyboard = ServiceHarness()
        "su3cl3".forEach { keyboard.press(KeyAction.Zhuyin(it)) }
        keyboard.press(KeyAction.Enter)
        assertEquals(listOf(6L, 0L, 0L), recorded().keysAndChoices())
    }

    @Test
    fun theLetterGroupKeysOfTheFourteenAndEighteenKeyLayoutsCount() {
        switchOn("statistics.enabled")
        keyboardType(SettingsStore.KEYBOARD_14)
        val fourteen = ServiceHarness()
        fourteen.press(KeyAction.Group("qw"))
        fourteen.service.onFinishInputView(false)
        keyboardType(SettingsStore.KEYBOARD_18)
        val keyboard = ServiceHarness()
        keyboard.press(KeyAction.Group("we"))
        keyboard.service.onFinishInputView(false)
        assertEquals(2L, recorded().keyPresses)
    }

    @Test
    fun hardwareBopomofoKeysCount() {
        switchOn("statistics.enabled")
        zhuyinScheme()
        val keyboard = ServiceHarness()
        keyboard.hardware(
            KeyEvent.KEYCODE_S,
            KeyEvent.KEYCODE_U,
            KeyEvent.KEYCODE_3,
            KeyEvent.KEYCODE_C,
            KeyEvent.KEYCODE_L,
            KeyEvent.KEYCODE_3,
            KeyEvent.KEYCODE_ENTER
        )
        val day = recorded()
        assertEquals(CharCounts(chinese = 2), day.chars)
        assertEquals(listOf(6L, 0L, 0L), day.keysAndChoices())
    }

    @Test
    fun hardwareTypingInAPasswordFieldRecordsNothing() {
        switchOn("statistics.enabled")
        val keyboard = ServiceHarness(password)
        keyboard.hardware(KeyEvent.KEYCODE_N, KeyEvent.KEYCODE_I, KeyEvent.KEYCODE_SPACE)
        keyboard.service.onFinishInputView(false)
        nothingRecorded()
    }

    @Test
    fun keysOfAnAbandonedSpellingAreKeptWhenTheKeyboardCloses() {
        switchOn("statistics.enabled")
        val keyboard = ServiceHarness()
        keyboard.type("nihao")
        keyboard.service.onFinishInputView(false)
        assertEquals(5L, recorded().keyPresses)
    }

    @Test
    fun whatIsHeldIsWrittenWhenTheKeyboardGoesAwayOrTheFieldChangesOrMemoryRunsShort() {
        val leaving = listOf<(ServiceHarness) -> Unit>(
            { it.service.onFinishInputView(false) },
            { it.service.onStartInput(EditorInfo().also { info -> info.inputType = password }, false) },
            { it.service.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_COMPLETE) },
            { it.service.onDestroy() }
        )
        switchOn("statistics.enabled")
        for ((round, leave) in leaving.withIndex()) {
            val keyboard = ServiceHarness()
            keyboard.type("nihao")
            keyboard.press(KeyAction.Space)
            assertEquals(round > 0, written())
            leave(keyboard)
            settle()
            assertEquals(2 * (round + 1), StatisticsStore(application).read().days.single().chars.total)
        }
    }

    @Test
    fun aStalledStatisticsWriteDoesNotHoldUpTheDiagnosticLog() {
        switchOn("statistics.enabled", "general.diagnostic_log")
        val release = CountDownLatch(1)
        statisticsExecutor.execute { release.await(30, TimeUnit.SECONDS) }
        try {
            val keyboard = ServiceHarness()
            keyboard.type("nihao")
            keyboard.press(KeyAction.Space)
            keyboard.service.onDestroy()
            val done = CountDownLatch(1)
            dataExecutor.execute { done.countDown() }
            assertTrue(done.await(5, TimeUnit.SECONDS))
            assertFalse(application.getDatabasePath("statistics.db").exists())
            val directory = File(application.noBackupFilesDir, "diagnostics")
            assertTrue(directory.listFiles().orEmpty().any { "service_stopped" in it.readText() })
        } finally {
            release.countDown()
        }
        settle()
    }

    private fun copy(text: String) {
        val clipboard = application.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("test", text))
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun history() = ClipboardHistory(application).entries()

    @Test
    fun copyingInAnOrdinaryFieldReachesTheClipboardHistory() {
        ServiceHarness()
        copy("普通内容")
        assertEquals(listOf("普通内容"), history())
    }

    @Test
    fun copyingInAPasswordFieldLeavesNoHistory() {
        ServiceHarness(password)
        copy("密码内容")
        assertEquals(emptyList<String>(), history())
    }

    @Test
    fun copyingInAFieldThatAsksNotToBeLearnedFromLeavesNoHistory() {
        val keyboard = ServiceHarness()
        val info = EditorInfo().also {
            it.inputType = InputType.TYPE_CLASS_TEXT
            it.imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        }
        keyboard.service.onStartInput(info, false)
        copy("无痕内容")
        assertEquals(emptyList<String>(), history())
    }
}
