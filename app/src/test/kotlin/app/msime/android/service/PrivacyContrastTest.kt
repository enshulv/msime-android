/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Looper
import android.text.InputType
import android.view.inputmethod.EditorInfo
import app.msime.android.R
import app.msime.android.clipboard.ClipboardHistory
import app.msime.android.core.MsimeEngine
import app.msime.android.data.AppModeRepository
import app.msime.android.data.GlyphFilter
import app.msime.android.data.dataExecutor
import app.msime.android.data.statistics.StatisticsStore
import app.msime.android.data.statisticsExecutor
import app.msime.android.engine.enterMode
import app.msime.android.keyboard.KeyAction
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

private const val APP = "org.example.app"

private const val OPEN =
    "learning=1 statistics=1 clipboard=1 recent=1 modeRecent=1 language=1 appLanguage=1 diagnostics=1 adjust=1"
private const val CLOSED =
    "learning=0 statistics=0 clipboard=0 recent=0 modeRecent=0 language=0 appLanguage=0 diagnostics=0 adjust=0"

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN")
class PrivacyContrastTest {
    private val textPassword = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD

    @Before
    fun switchOnWhatIsOffByDefault() {
        GlyphFilter.glyphs = { true }
        val editor = settingsPreferences().edit()
        editor.putBoolean(SettingKeys.StatisticsEnabled.STORAGE, true)
        editor.putBoolean(SettingKeys.GeneralDiagnosticLog.STORAGE, true)
        editor.putBoolean(SettingKeys.UtilityClipboardHistory.STORAGE, true)
        editor.commit()
    }

    @After
    fun askTheDeviceAgain() {
        GlyphFilter.glyphs = GlyphFilter.deviceGlyphs
    }

    private fun settle() {
        val executors = listOf(dataExecutor, statisticsExecutor)
        val done = CountDownLatch(executors.size)
        for (executor in executors) executor.execute { done.countDown() }
        check(done.await(10, TimeUnit.SECONDS))
    }

    private fun diagnostics() = File(application.noBackupFilesDir, "diagnostics")

    private fun log(): String {
        settle()
        return diagnostics().listFiles().orEmpty().joinToString("") { it.readText() }
    }

    private fun info(type: Int, options: Int = 0) = EditorInfo().also {
        it.inputType = type
        it.imeOptions = options
        it.packageName = APP
    }

    private fun ServiceHarness.enter(info: EditorInfo) {
        service.onStartInput(info, false)
        service.onStartInputView(info, false)
    }

    private fun copy(text: String) {
        val clipboard = application.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("test", text))
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun ServiceHarness.speakChinese() {
        if (languageMode != MsimeEngine.MODE_CHINESE) press(KeyAction.Language)
    }

    private fun flag(value: Boolean) = if (value) 1 else 0

    private fun observe(type: Int, options: Int = 0): String {
        val keyboard = ServiceHarness(type)
        settle()
        diagnostics().deleteRecursively()
        keyboard.enter(info(type, options))

        val learning = keyboard.engine.getOption(MsimeEngine.OPT_LEARNING)
        val diagnosed = "input_started" in log()

        keyboard.press(KeyAction.Language)
        val language = settingsPreferences().contains(SettingsStore.K_ENGLISH_MODE)
        settingsPreferences().edit().putString(SettingKeys.InputImeModeScope.STORAGE, "app").commit()
        keyboard.press(KeyAction.Language)
        val appLanguage = AppModeRepository.of(application).english(APP) != null
        keyboard.speakChinese()

        copy("复制的内容")
        val clipped = ClipboardHistory(application).entries().isNotEmpty()

        keyboard.type("nihao")
        keyboard.keys.onCandidateLongPress(1, keyboard.engine.candidates()[1].text, 0f, 0f)
        val adjust = application.getString(R.string.candidate_delete) in keyboard.menu()
        keyboard.press(KeyAction.Space)
        keyboard.service.onFinishInputView(false)
        settle()
        val counted = application.getDatabasePath("statistics.db").exists()

        keyboard.enter(info(type, options))
        keyboard.speakChinese()
        keyboard.press(KeyAction.Symbols)
        keyboard.unified.onItemTap(0, "※")
        val tapped = "※" in storedRecents()
        keyboard.keys.onClose()
        check(keyboard.engine.enterMode('S'))
        keyboard.type("xl")
        keyboard.press(KeyAction.Punctuation(','))
        val chosen = "α" in storedRecents()

        return "learning=${flag(learning)} statistics=${flag(counted)} clipboard=${flag(clipped)} " +
            "recent=${flag(tapped)} modeRecent=${flag(chosen)} language=${flag(language)} " +
            "appLanguage=${flag(appLanguage)} diagnostics=${flag(diagnosed)} adjust=${flag(adjust)}"
    }

    @Test
    fun anOrdinaryFieldRecordsEverything() {
        assertEquals(OPEN, observe(InputType.TYPE_CLASS_TEXT))
    }

    @Test
    fun anEmailFieldRecordsEverything() {
        val email = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
        assertEquals(OPEN, observe(email))
    }

    @Test
    fun aTextPasswordFieldRecordsNothing() {
        assertEquals(CLOSED, observe(textPassword))
    }

    @Test
    fun aWebPasswordFieldRecordsNothing() {
        assertEquals(CLOSED, observe(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD))
    }

    @Test
    fun aVisiblePasswordFieldRecordsNothing() {
        assertEquals(CLOSED, observe(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD))
    }

    @Test
    fun aNumberPasswordFieldRecordsNothing() {
        assertEquals(CLOSED, observe(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD))
    }

    @Test
    fun aFieldThatAsksNotToBeLearnedFromStillKeepsTheGlobalLanguage() {
        assertEquals(
            CLOSED.replace("language=0 appLanguage", "language=1 appLanguage"),
            observe(InputType.TYPE_CLASS_TEXT, EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)
        )
    }

    @Test
    fun countsHeldFromAnOrdinaryFieldAreWrittenByACommitInAPasswordField() {
        val keyboard = ServiceHarness()
        keyboard.type("nihao")
        keyboard.enter(info(textPassword))
        keyboard.type("a")
        settle()
        assertEquals(5L, StatisticsStore(application).read().days.single().keyPresses)
    }

    @Test
    fun leavingAPasswordFieldLetsTheNextCopyBeKept() {
        val keyboard = ServiceHarness(textPassword)
        keyboard.service.onFinishInput()
        copy("离开之后")
        assertEquals(listOf("离开之后"), ClipboardHistory(application).entries())
    }
}
