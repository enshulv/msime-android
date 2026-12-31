package app.msime.android.service

import android.view.KeyEvent
import app.msime.android.editor.Editors
import app.msime.android.editor.TextEditorModel
import app.msime.android.engine.enterMode
import app.msime.android.keyboard.KeyAction
import app.msime.android.settings.ChineseScheme
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LeavingLeftoversTest {
    private fun nineKeys() {
        settingsPreferences().edit().putInt("keyboard_type", SettingsStore.KEYBOARD_9).commit()
    }

    private fun on(editor: TextEditorModel) = ServiceHarness(editor = editor)

    private fun TextEditorModel.afterSwitchingLanguage(compose: ServiceHarness.() -> Unit): String {
        val keyboard = on(this)
        keyboard.compose()
        settle()
        keyboard.press(KeyAction.Language)
        settle()
        assertFalse(keyboard.engine.composing())
        return text
    }

    private fun ServiceHarness.nineKeyWord() = "64".forEach { press(KeyAction.Digit(it)) }

    private fun ServiceHarness.zhuyinWord() = "su3c".forEach { press(KeyAction.Zhuyin(it)) }

    private fun ServiceHarness.japaneseWord() {
        service.onKeyDown(
            KeyEvent.KEYCODE_R,
            KeyEvent(0, 0, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_R, 0, KeyEvent.META_CTRL_ON or KeyEvent.META_SHIFT_ON)
        )
        type("kana")
    }

    private fun switchingKeepsWhatIsShown(editor: () -> TextEditorModel) {
        nineKeys()
        settingsPreferences().edit().putBoolean("keybindings.toggle_japanese_ctrl_shift_r", true).commit()
        assertEquals("前ni", editor().afterSwitchingLanguage { nineKeyWord() })
        settingsPreferences().edit().putInt("keyboard_type", SettingsStore.KEYBOARD_26).commit()
        assertEquals("前かな", editor().afterSwitchingLanguage { japaneseWord() })
        settingsPreferences().edit().clear().putInt("chinese_scheme", ChineseScheme.ZHUYIN.stored).commit()
        assertEquals("前你ㄏ", editor().afterSwitchingLanguage { zhuyinWord() })
    }

    @Test
    fun switchingLanguageKeepsWhatAFieldThatReportsAtOnceShows() = switchingKeepsWhatIsShown { Editors.direct("前") }

    @Test
    fun switchingLanguageKeepsWhatAFieldThatReportsLateShows() =
        switchingKeepsWhatIsShown { Editors.plain().also { it.replace("前") } }

    @Test
    fun hidingTheKeyboardAfterTheFieldLetGoOfThePinyinDoesNotRepeatIt() {
        val keyboard = ServiceHarness()
        keyboard.type("nihao")
        keyboard.editorLetsGoOfComposing()

        keyboard.service.onFinishInputView(false)

        assertEquals("nihao", keyboard.screen)
    }

    private fun leftAfterHiding(compose: ServiceHarness.() -> Unit): Pair<String, String> {
        val field = Editors.direct("前")
        val keyboard = on(field)
        keyboard.compose()
        val shown = field.text
        keyboard.service.onFinishInputView(false)
        return shown to field.text
    }

    private fun preference(name: String, value: String) {
        settingsPreferences().edit().putString(name, value).commit()
    }

    private fun shuangpinShowingFullPinyin() {
        settingsPreferences().edit().putInt("chinese_scheme", ChineseScheme.SHUANGPIN.stored).commit()
        settingsPreferences().edit().putBoolean("appearance.tsf_preedit_shuangpin_quanpin", true).commit()
        preference("appearance.field_preedit_style", "pinyin")
    }

    @Test
    fun fullWidthLeavesTheLettersAsTheFieldShowsThem() {
        settingsPreferences().edit().putBoolean("opt_full_width", true).commit()
        assertEquals("前ni" to "前ni", leftAfterHiding { type("ni") })
    }

    @Test
    fun aFieldShowingFullPinyinForShuangpinIsLeftWithIt() {
        shuangpinShowingFullPinyin()
        assertEquals("前ni'hao" to "前nihao", leftAfterHiding { type("nihc") })
    }

    @Test
    fun aFieldIsLeftWithTheFormItShowsWhateverTheBarShows() {
        shuangpinShowingFullPinyin()
        preference("appearance.field_preedit_style", "raw")
        assertEquals("前nihao" to "前nihao", leftAfterHiding { type("nihc") })
        settingsPreferences().edit().putBoolean("appearance.tsf_preedit_shuangpin_quanpin", false).commit()
        assertEquals("前nihc" to "前nihc", leftAfterHiding { type("nihc") })
    }

    @Test
    fun aNineKeyReadingOfTwoSyllablesIsLeftWithoutItsSeparator() {
        nineKeys()
        preference("appearance.field_preedit_style", "pinyin")
        assertEquals("前ni'hao" to "前nihao", leftAfterHiding { "64426".forEach { press(KeyAction.Digit(it)) } })
    }

    @Test
    fun aNineKeyReadingShownUnderTheDefaultStyleIsLeftWithoutItsSeparator() {
        nineKeys()
        val (shown, left) = leftAfterHiding { "64426".forEach { press(KeyAction.Digit(it)) } }
        assertEquals("前nihao", left)
        assertFalse(shown.any(Char::isDigit))
    }

    @Test
    fun aSeparatorTypedByHandIsNotLeftInTheField() {
        assertEquals("前xi'an" to "前xian", leftAfterHiding { type("xi'an") })
    }

    @Test
    fun aFieldWithoutInlinePreeditTakesTheLettersOnlyOnASwitch() {
        preference("appearance.field_preedit_style", "empty")
        assertEquals("前" to "前", leftAfterHiding { type("nihao") })
        assertEquals("前nihao", Editors.direct("前").afterSwitchingLanguage { type("nihao") })
    }

    @Test
    fun aFieldTheApplicationClearedWithoutSayingSoStaysEmpty() {
        preference("appearance.field_preedit_style", "pinyin")
        val field = Editors.direct()
        val keyboard = on(field)
        keyboard.type("nihao")
        field.replace("")

        keyboard.service.onFinishInputView(false)

        assertEquals("", field.text)
    }

    @Test
    fun aNineKeyReadingNeverOverwritesWhatTheApplicationPutInTheField() {
        nineKeys()
        val field = Editors.direct()
        val keyboard = on(field)
        "64426".forEach { keyboard.press(KeyAction.Digit(it)) }
        field.replace("hello world")

        keyboard.service.onFinishInputView(false)

        assertEquals("hello world", field.text)
    }

    @Test
    fun switchingLanguageRemovesTheSpellingWhenItIsSetToBeDiscardedOnBlur() {
        settingsPreferences().edit().putBoolean(SettingKeys.InputDiscardSpellingOnBlur.STORAGE, true).commit()
        assertEquals("前", Editors.direct("前").afterSwitchingLanguage { type("nihao") })
    }

    private fun switchingSchemeKeeps(typed: String, change: () -> Unit) {
        val field = Editors.direct()
        val keyboard = on(field)
        keyboard.type(typed)

        change()
        keyboard.service.onStartInputView(field.info, false)

        assertFalse(keyboard.engine.composing())
        assertEquals(typed, field.text)
    }

    @Test
    fun switchingToAnotherSchemeKeepsTheTypedPinyin() = switchingSchemeKeeps("nihao") {
        settingsPreferences().edit().putInt("chinese_scheme", ChineseScheme.SHUANGPIN.stored).commit()
    }

    @Test
    fun switchingTheKeyboardLayoutKeepsTheTypedPinyin() = switchingSchemeKeeps("nihao") { nineKeys() }

    @Test
    fun switchingSchemeKeepsTheNineKeyReadingRatherThanTheDigits() {
        nineKeys()
        val field = Editors.direct()
        val keyboard = on(field)
        keyboard.nineKeyWord()

        settingsPreferences().edit().putInt("keyboard_type", SettingsStore.KEYBOARD_26).commit()
        keyboard.service.onStartInputView(field.info, false)

        assertEquals("ni", field.text)
    }

    @Test
    fun switchingSchemeDiscardsAQuickMode() {
        val field = Editors.direct("前")
        val keyboard = on(field)
        check(keyboard.engine.enterMode('V'))
        keyboard.type("12")

        settingsPreferences().edit().putInt("chinese_scheme", ChineseScheme.SHUANGPIN.stored).commit()
        keyboard.service.onStartInputView(field.info, false)

        assertEquals("前", field.text)
    }

    @Test
    fun shiftEnterOnAShuangpinStringThatSpellsNothingCommitsItAsTyped() {
        settingsPreferences().edit().putInt("chinese_scheme", ChineseScheme.SHUANGPIN.stored).commit()
        val field = Editors.direct()
        val keyboard = on(field)
        keyboard.type("iPhone")

        val meta = KeyEvent.META_SHIFT_ON
        keyboard.service.onKeyDown(
            KeyEvent.KEYCODE_ENTER,
            KeyEvent(0, 0, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER, 0, meta)
        )

        assertEquals("iPhone", field.text)
    }

    @Test
    fun hardwareEnterOnNineKeysCommitsTheReadingAndKeepsTheKey() {
        nineKeys()
        val field = Editors.direct()
        val keyboard = on(field)
        "64426".forEach { keyboard.press(KeyAction.Digit(it)) }

        val down = KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER)
        val taken = keyboard.service.onKeyDown(KeyEvent.KEYCODE_ENTER, down)

        assertFalse(keyboard.engine.composing())
        assertEquals("nihao", field.text)
        assertTrue(taken)
    }

    @Test
    fun pinyinLeftByMovingTheCursorLosesItsSpacesAndTheCursorStaysPut() {
        val field = Editors.direct("前")
        val keyboard = on(field)
        keyboard.type("nihao")
        keyboard.reportCursor()

        keyboard.tapAt(0)

        assertEquals("前nihao", field.text)
        assertEquals(0, field.selectionStart)
        assertEquals(0, field.selectionEnd)
        assertFalse(keyboard.engine.composing())
    }
}
