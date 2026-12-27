/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.content.res.Configuration
import android.os.Binder
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputBinding
import android.view.inputmethod.InputConnection
import app.msime.android.core.MsimeEngine
import app.msime.android.ime.EditorGateway
import app.msime.android.ime.HardwareController
import app.msime.android.ime.HardwareInput
import app.msime.android.ime.LanguageState
import app.msime.android.ime.Stroke
import app.msime.android.keyboard.CandidateView
import app.msime.android.keyboard.ExpandedCandidateView
import app.msime.android.keyboard.KeyAction
import app.msime.android.settings.SettingsStore
import app.msime.android.testing.permit
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.shadows.ShadowToast

@RunWith(RobolectricTestRunner::class)
class HardwareKeyboardServiceTest {
    private fun fieldOf(target: Any, name: String) = generateSequence<Class<*>>(target.javaClass) { it.superclass }
        .flatMap { it.declaredFields.asSequence() }
        .first { it.name == name }
        .also { it.isAccessible = true }

    private fun get(target: Any, name: String): Any? = fieldOf(target, name).get(target)

    private fun set(target: Any, name: String, value: Any?) = fieldOf(target, name).set(target, value)

    private val ServiceHarness.strip get() = candidateStrip

    private fun ServiceHarness.down(code: Int, meta: Int = 0, repeat: Int = 0) =
        service.onKeyDown(code, KeyEvent(0, 0, KeyEvent.ACTION_DOWN, code, repeat, meta))

    private fun ServiceHarness.up(code: Int) = service.onKeyUp(code, KeyEvent(0, 0, KeyEvent.ACTION_UP, code, 0))

    private fun ServiceHarness.key(code: Int, meta: Int = 0) = down(code, meta).also { up(code) }

    private fun ServiceHarness.keys(text: String) =
        text.forEach { assertTrue("$it", key(KeyEvent.KEYCODE_A + (it - 'a'))) }

    private fun editor(type: Int = InputType.TYPE_CLASS_TEXT, app: String = "com.example.one") = EditorInfo().also {
        it.inputType = type
        it.packageName = app
    }

    private fun attachedKeyboard() = RuntimeEnvironment.setQualifiers("+keysexposed-qwerty")

    private fun string(name: String, value: String) = settingsPreferences().edit().putString(name, value).commit()

    private fun flag(name: String, value: Boolean) = settingsPreferences().edit().putBoolean(name, value).commit()

    private fun modeFile() = File(application.noBackupFilesDir, "app-modes").let {
        if (it.exists()) it.readText() else ""
    }

    @Test
    fun aDigitTypedIntoANumberFieldFirstCommitsTheCompositionOfTheSoftKeys() {
        val harness = ServiceHarness(InputType.TYPE_CLASS_NUMBER)
        harness.type("ni")
        val first = harness.engine.candidates().first().text
        assertFalse(harness.key(KeyEvent.KEYCODE_1))
        assertEquals(first, harness.screen)
        assertFalse(harness.engine.composing())
    }

    @Test
    fun aLoneShiftOverANineKeyLayoutLeavesTheTypedLetters() {
        settingsPreferences().edit().putInt("keyboard_type", SettingsStore.KEYBOARD_9).commit()
        val harness = ServiceHarness()
        harness.keys("nihao")
        harness.key(KeyEvent.KEYCODE_SHIFT_LEFT)
        assertEquals("nihao", harness.screen)
        assertFalse(harness.engine.composing())
    }

    @Test
    fun theJapaneseShortcutLeavesTheTypedLetters() {
        flag("keybindings.toggle_japanese_ctrl_shift_r", true)
        val harness = ServiceHarness()
        harness.keys("nihao")
        harness.key(KeyEvent.KEYCODE_R, KeyEvent.META_CTRL_ON or KeyEvent.META_SHIFT_ON)
        assertEquals("nihao", harness.screen)
        assertEquals(MsimeEngine.MODE_JAPANESE, harness.languageMode)
    }

    @Test
    fun finishingOnAShortCandidateCommitsTheRestOfTheCompositionToo() {
        val harness = ServiceHarness()
        harness.keys("nihaoma")
        val single = harness.engine.candidates().indexOfFirst { it.text.length == 1 }
        assertTrue(single > 0)
        val chosen = harness.engine.candidates()[single].text
        harness.input.finish(single)
        assertFalse(harness.engine.composing())
        assertEquals(chosen, harness.screen.take(1))
        assertEquals(harness.screen, 3, harness.screen.length)
    }

    @Test
    fun theFirstCharacterOfAWordOutsideTheBasicPlaneIsCommittedWhole() {
        val harness = ServiceHarness()
        val rare = String(Character.toChars(0x20000))
        harness.engine.addUserWord(permit, "ni'hao", rare + "好")
        harness.keys("nihao")
        val index = harness.engine.candidates().indexOfFirst { it.text == rare + "好" }
        assertTrue(index >= 0)
        harness.input.selectHan(index, false)
        assertEquals(rare, harness.screen)
    }

    @Test
    fun theNumberPadSlashBelongsToAnExpression() {
        val harness = ServiceHarness()
        listOf(KeyEvent.KEYCODE_V, KeyEvent.KEYCODE_1, KeyEvent.KEYCODE_0).forEach { harness.key(it) }
        val controller = get(get(harness.service, "hardware")!!, "controller") as HardwareController
        controller.onKeyDown(Stroke(KeyEvent.KEYCODE_NUMPAD_DIVIDE, '/'), 0L)
        harness.key(KeyEvent.KEYCODE_4)
        assertEquals("v10/4", harness.engine.raw())
        assertEquals(emptyList<String>(), harness.committed)
    }

    @Test
    fun aMarkCommitsTheHighlightedCandidateAndThenItself() {
        val harness = ServiceHarness()
        harness.keys("ni")
        val second = harness.engine.candidates()[1].text
        harness.key(KeyEvent.KEYCODE_DPAD_RIGHT)
        harness.key(KeyEvent.KEYCODE_1, KeyEvent.META_SHIFT_ON)
        assertEquals("$second！", harness.screen)
    }

    @Test
    fun aHardwareLetterBringsUpTheWindowItNeedsToBeSeen() {
        attachedKeyboard()
        val harness = ServiceHarness()
        harness.keys("ni")
        assertEquals(1, harness.window.requests)
        assertEquals("ni", harness.screen)
    }

    @Test
    fun aLetterIsLeftToTheApplicationWhileNoWindowCanBeHad() {
        val harness = ServiceHarness()
        val surface = object : HardwareInput.Surface {
            override val engineReady = true
            override val panelOpen = false
            override val editorAttached = true
            override fun ensureShown() = false
            override fun strip(): CandidateView? = null
            override fun grid(): ExpandedCandidateView? = null
            override fun refresh() = Unit
            override fun closePanel() = Unit
            override fun toolbarAction(action: String) = Unit
            override fun languageChanged() = Unit
            override fun notify(message: Int) = Unit
        }
        val gateway = get(harness.service, "editor") as EditorGateway
        val input = HardwareInput(
            { harness.engine },
            gateway,
            get(harness.service, "languages") as LanguageState,
            SettingsStore(application),
            harness.input,
            surface
        )
        val code = KeyEvent.KEYCODE_N
        assertFalse(input.keyDown(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, code, 0)))
        assertFalse(harness.engine.composing())
        assertEquals(emptyList<String>(), harness.edits)
    }

    @Test
    fun theEditorKeepsUpWithTheCompositionWithoutACandidateStrip() {
        val harness = ServiceHarness()
        harness.keys("n")
        harness.dropCandidateView()
        harness.keys("i")
        assertEquals("ni", harness.screen)
    }

    @Test
    fun anImplicitShowRequestIsAcceptedWithAHardwareKeyboard() {
        attachedKeyboard()
        val harness = ServiceHarness()
        assertTrue(harness.service.onShowInputRequested(0, false))
    }

    @Test
    fun theTopRowStaysWhenTheSystemHidesTheSoftKeys() {
        attachedKeyboard()
        val harness = ServiceHarness()
        assertTrue(harness.service.onEvaluateInputViewShown())
        harness.keys("ni")
        assertEquals(View.GONE, harness.keyboardView.visibility)
        assertEquals(View.VISIBLE, harness.strip.visibility)
    }

    @Test
    fun nothingIsTakenWhileNoEditorIsAttached() {
        val harness = ServiceHarness()
        val fallback = get(harness.service, "mStartedInputConnection") as InputConnection
        set(harness.service, "mInputBinding", InputBinding(fallback, Binder(), 0, 0))
        set(harness.service, "mInputConnection", fallback)
        set(harness.service, "mStartedInputConnection", null)
        assertFalse(harness.key(KeyEvent.KEYCODE_W))
        assertFalse(harness.key(KeyEvent.KEYCODE_SHIFT_LEFT))
        assertFalse(harness.engine.composing())
        assertEquals(MsimeEngine.MODE_CHINESE, harness.languageMode)
    }

    @Test
    fun aTerminalWithARealConnectionStillTakesLetters() {
        val harness = ServiceHarness(InputType.TYPE_NULL)
        harness.keys("ni")
        assertEquals("ni", harness.engine.raw())
    }

    @Test
    fun numberPhoneAndDateFieldsKeepEveryPrintableKey() {
        val types = listOf(
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL,
            InputType.TYPE_CLASS_PHONE,
            InputType.TYPE_CLASS_DATETIME
        )
        for (type in types) {
            val harness = ServiceHarness(type)
            assertFalse(harness.key(KeyEvent.KEYCODE_3))
            assertFalse(harness.key(KeyEvent.KEYCODE_PERIOD))
            assertFalse(harness.key(KeyEvent.KEYCODE_NUMPAD_DOT))
            assertEquals(emptyList<String>(), harness.committed)
        }
    }

    @Test
    fun aLoneShiftReachesTheLanguageSwitchThroughBothKeyHandlers() {
        val harness = ServiceHarness()
        harness.key(KeyEvent.KEYCODE_SHIFT_LEFT)
        assertEquals(MsimeEngine.MODE_ENGLISH, harness.languageMode)
    }

    @Test
    fun aLoneShiftWhileComposingLeavesTheTypedLetters() {
        val harness = ServiceHarness()
        harness.keys("nihao")
        harness.key(KeyEvent.KEYCODE_SHIFT_LEFT)
        assertEquals("nihao", harness.screen)
        assertFalse(harness.engine.composing())
    }

    @Test
    fun theLanguageNamedOnTheWayBackIsJapanese() {
        flag("japanese_mode", true)
        val harness = ServiceHarness()
        harness.key(KeyEvent.KEYCODE_SHIFT_LEFT)
        harness.key(KeyEvent.KEYCODE_SHIFT_LEFT)
        assertEquals(MsimeEngine.MODE_JAPANESE, harness.languageMode)
        assertEquals("日语输入", ShadowToast.getTextOfLatestToast())
        assertEquals("日", harness.keyboardView.languageBadge)
    }

    @Test
    fun japaneseChosenBeforeTheUpgradeIsStillJapanese() {
        flag("japanese_mode", true)
        flag(SettingsStore.K_ENGLISH_MODE, true)
        assertEquals(MsimeEngine.MODE_JAPANESE, ServiceHarness().languageMode)
    }

    @Test
    fun englishChosenAfterTheUpgradeStaysChosen() {
        flag("japanese_mode", true)
        ServiceHarness().key(KeyEvent.KEYCODE_SHIFT_LEFT)
        assertEquals(MsimeEngine.MODE_ENGLISH, ServiceHarness().languageMode)
    }

    @Test
    fun theWidthAndPunctuationShortcutsEachTurnTheirOwnSetting() {
        val harness = ServiceHarness()
        val ctrlShift = KeyEvent.META_CTRL_ON or KeyEvent.META_SHIFT_ON
        assertTrue(harness.key(KeyEvent.KEYCODE_SPACE, ctrlShift))
        assertTrue(settingsPreferences().getBoolean("opt_full_width", false))
        assertTrue(settingsPreferences().getBoolean("opt_chinese_punctuation", true))
        assertTrue(harness.key(KeyEvent.KEYCODE_PERIOD, KeyEvent.META_CTRL_ON))
        assertFalse(settingsPreferences().getBoolean("opt_chinese_punctuation", true))
        assertTrue(settingsPreferences().getBoolean("opt_full_width", false))
    }

    @Test
    fun fullWidthWidensTheSpaceAndDigitsTypedOnTheKeyboard() {
        flag("opt_full_width", true)
        val harness = ServiceHarness()
        assertTrue(harness.key(KeyEvent.KEYCODE_1))
        assertTrue(harness.key(KeyEvent.KEYCODE_SPACE))
        assertEquals(listOf("１", "\u3000"), harness.committed)
    }

    @Test
    fun aCapsLockedMarkGoesToTheApplicationAsTyped() {
        val harness = ServiceHarness()
        assertFalse(harness.key(KeyEvent.KEYCODE_COMMA, KeyEvent.META_CAPS_LOCK_ON))
        assertEquals(emptyList<String>(), harness.committed)
    }

    @Test
    fun pagingFromTheKeyboardTurnsThePageOfTheStrip() {
        val harness = ServiceHarness()
        harness.keys("shi")
        assertTrue(harness.key(KeyEvent.KEYCODE_PAGE_DOWN))
        assertEquals(1, harness.strip.page)
    }

    @Test
    fun candidatesAreNumberedByPageWhileTheHardwareKeyboardIsInUse() {
        val harness = ServiceHarness()
        harness.keys("shi")
        harness.key(KeyEvent.KEYCODE_PAGE_DOWN)
        assertEquals("1", harness.strip.label(0))
        assertEquals("2", harness.strip.label(1))
    }

    @Test
    fun theSoftKeyboardKeepsItsRunningNumbers() {
        val harness = ServiceHarness()
        harness.keys("sh")
        harness.type("i")
        harness.strip.nextPage()
        assertEquals("${harness.strip.pageLength + 1}", harness.strip.label(0))
    }

    @Test
    fun theSwipePagingSwitchReachesTheStrip() {
        flag("android.candidate_swipe_paging", false)
        assertFalse(ServiceHarness().strip.style.swipePaging)
    }

    @Test
    fun aCharacterOutsideAsciiCommitsTheCompositionFirstAndIsNotTaken() {
        val harness = ServiceHarness()
        harness.keys("ni")
        val first = harness.engine.candidates().first().text
        val hardware = get(harness.service, "hardware")!!
        val make = hardware.javaClass.getDeclaredMethod("controllerFor", MsimeEngine::class.java)
        make.isAccessible = true
        val controller = make.invoke(hardware, harness.engine) as HardwareController
        assertFalse(controller.onKeyDown(Stroke(KeyEvent.KEYCODE_3, '\u00A3'), 0))
        assertEquals(listOf(first), harness.committed)
        assertFalse(harness.engine.composing())
    }

    @Test
    fun theNativeBoundaryRefusesCharactersOutsideAscii() {
        val engine = ServiceHarness().engine
        assertFalse(engine.inputLetter('\u0161').accepted)
        assertFalse(engine.composing())
        assertEquals("", engine.punctuation('\u012C'))
    }

    @Test
    fun aHeldEnterNeverReachesTheApplication() {
        val harness = ServiceHarness()
        harness.keys("ni")
        assertTrue(harness.down(KeyEvent.KEYCODE_ENTER))
        assertTrue(harness.down(KeyEvent.KEYCODE_ENTER, repeat = 1))
        assertTrue(harness.up(KeyEvent.KEYCODE_ENTER))
    }

    @Test
    fun aKeyTakenBeforeARestartKeepsItsRelease() {
        val harness = ServiceHarness()
        harness.keys("ni")
        assertTrue(harness.down(KeyEvent.KEYCODE_ENTER))
        harness.service.onStartInput(editor(), true)
        assertTrue(harness.up(KeyEvent.KEYCODE_ENTER))
    }

    private fun restartedByConfiguration(change: Configuration.() -> Unit): ServiceHarness {
        attachedKeyboard()
        val harness = ServiceHarness()
        harness.keys("nih")
        set(harness.service, "mInputStarted", true)
        val next = Configuration(harness.service.resources.configuration).apply(change)
        harness.service.onConfigurationChanged(next)
        return harness
    }

    @Test
    fun unpluggingTheKeyboardKeepsTheComposition() {
        val harness = restartedByConfiguration { keyboard = Configuration.KEYBOARD_NOKEYS }
        assertTrue(harness.engine.composing())
        assertEquals("nih", harness.engine.raw())
    }

    @Test
    fun anyOtherRestartStillClearsTheComposition() {
        val harness = restartedByConfiguration { orientation = Configuration.ORIENTATION_LANDSCAPE }
        assertFalse(harness.engine.composing())
    }

    @Test
    fun aHardwareLetterClosesAnOpenPanelSoItsCandidatesShow() {
        val harness = ServiceHarness()
        harness.press(KeyAction.Symbols)
        assertNotEquals(View.VISIBLE, harness.keyboardView.visibility)
        harness.keys("n")
        assertEquals(View.VISIBLE, harness.keyboardView.visibility)
        assertEquals(View.VISIBLE, harness.strip.visibility)
    }

    private fun switchInApp(info: EditorInfo): String {
        string("input.ime_mode_scope", "app")
        val harness = ServiceHarness()
        harness.service.onStartInput(info, false)
        harness.key(KeyEvent.KEYCODE_SHIFT_LEFT)
        return modeFile()
    }

    @Test
    fun aSwitchInAnOrdinaryFieldIsRecordedWhileLanguagesAreKeptPerApplication() {
        assertTrue("com.example.one" in switchInApp(editor()))
    }

    @Test
    fun merelyTypingInAnApplicationLeavesNoTrace() {
        string("input.ime_mode_scope", "app")
        ServiceHarness().service.onStartInput(editor(), false)
        assertEquals("", modeFile())
    }

    @Test
    fun passwordFieldsLeaveNoTrace() {
        val type = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        assertFalse("com.example.one" in switchInApp(editor(type)))
    }

    @Test
    fun incognitoFieldsLeaveNoTrace() {
        val info = editor().also { it.imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING }
        string("input.ime_mode_scope", "app")
        val harness = ServiceHarness()
        harness.service.onStartInput(info, false)
        harness.key(KeyEvent.KEYCODE_SHIFT_LEFT)
        assertEquals(MsimeEngine.MODE_ENGLISH, harness.languageMode)
        assertFalse("com.example.one" in modeFile())
        assertFalse(settingsPreferences().getBoolean(SettingsStore.K_ENGLISH_MODE, false))
    }

    @Test
    fun nothingIsRecordedWhileOneLanguageIsSharedByAll() {
        ServiceHarness().service.onStartInput(editor(), false)
        assertEquals("", modeFile())
    }

    @Test
    fun aKeyClaimedElsewhereCancelsALoneShift() {
        val harness = ServiceHarness()
        val input = get(harness.service, "hardware") as HardwareInput
        val shift = KeyEvent.KEYCODE_SHIFT_LEFT
        input.keyDown(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, shift, 0))
        input.claimedElsewhere()
        input.keyUp(KeyEvent(0, 0, KeyEvent.ACTION_UP, shift, 0))
        assertEquals(MsimeEngine.MODE_CHINESE, harness.languageMode)
    }
}
