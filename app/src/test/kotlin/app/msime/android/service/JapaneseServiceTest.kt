package app.msime.android.service

import android.graphics.RectF
import android.os.Looper
import android.text.InputType
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.TextView
import app.msime.android.R
import app.msime.android.core.MenuPanel
import app.msime.android.core.MsimeEngine
import app.msime.android.keyboard.KeyAction
import app.msime.android.keyboard.KeyPopup
import app.msime.android.keyboard.KeyboardLayouts
import app.msime.android.keyboard.KeyboardView
import app.msime.android.keyboard.PreeditChip
import app.msime.android.settings.SettingKeys
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class JapaneseServiceTest {
    @Before
    fun theFunctionRowHasSeparateSymbolAndNumberKeys() {
        settingsPreferences().edit().putString(SettingKeys.AndroidSymbolNumberKeys.STORAGE, "separate").commit()
    }

    private fun ServiceHarness.spaceBarLabel(): String =
        KeyboardView::class.java.getDeclaredField("languageLabel").apply {
            isAccessible = true
        }
            .get(keyboardView) as String

    @Test
    fun theSpaceBarNamesTheJapaneseState() {
        assertEquals("日本語", japanese().spaceBarLabel())
    }

    private fun japanese(): ServiceHarness {
        settingsPreferences().edit().putBoolean("japanese_mode", true).commit()
        return ServiceHarness()
    }

    private fun ServiceHarness.composed() =
        edits.last { it.startsWith("setComposingText ") }.removePrefix("setComposingText ")

    @Test
    fun spaceSwipesMoveTheCaretByKanaAndDeleteTakesTheUnitBeforeIt() {
        val keyboard = japanese()
        keyboard.type("sakana")

        keyboard.press(KeyAction.Space, KeyboardLayouts.ACTION_SWIPE_LEFT)
        keyboard.press(KeyAction.Delete)

        assertEquals("さな", keyboard.composed())
        assertFalse(keyboard.edits.contains("key ${KeyEvent.KEYCODE_DPAD_LEFT}"))
        assertEquals(emptyList<String>(), keyboard.committed)
    }

    private val ServiceHarness.readingChip: PreeditChip
        get() {
            return rootView.findViewById(R.id.preedit_chip)
        }

    private fun PreeditChip.drawnCaret(): Any? =
        PreeditChip::class.java.getDeclaredField("caret").also { it.isAccessible = true }.get(this)

    @Test
    fun theReadingLineDrawsTheCaretMovedByTheSoftAndTheHardwareKeyboard() {
        val keyboard = japanese()
        keyboard.type("sakana")
        assertEquals("さかな", keyboard.readingChip.getText())
        assertEquals(3, keyboard.readingChip.drawnCaret())

        keyboard.press(KeyAction.Space, KeyboardLayouts.ACTION_SWIPE_LEFT)
        assertEquals(2, keyboard.readingChip.drawnCaret())

        val down = KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT)
        keyboard.service.onKeyDown(down.keyCode, down)

        assertEquals("さかな", keyboard.readingChip.getText())
        assertEquals(1, keyboard.readingChip.drawnCaret())
        assertEquals(View.VISIBLE, keyboard.readingChip.visibility)
    }

    @Test
    fun enterOnAJapaneseCompositionOnlyConfirmsIt() {
        val keyboard = japanese()
        keyboard.type("sakana")

        keyboard.press(KeyAction.Enter)

        assertEquals(listOf("sakana"), keyboard.committed)
        assertFalse(keyboard.edits.contains("key ${KeyEvent.KEYCODE_ENTER}"))

        keyboard.press(KeyAction.Enter)

        assertTrue(keyboard.edits.contains("key ${KeyEvent.KEYCODE_ENTER}"))
    }

    @Test
    fun aSpaceSwipeWithNothingComposingStillMovesTheEditorCursor() {
        val keyboard = japanese()

        keyboard.press(KeyAction.Space, KeyboardLayouts.ACTION_SWIPE_RIGHT)

        assertEquals(listOf("key ${KeyEvent.KEYCODE_DPAD_RIGHT}"), keyboard.edits)
    }

    @Test
    fun theLongVowelKeyTypesTheMarkAndItsHoldDividesSyllables() {
        val keyboard = japanese()
        val key = KeyAction.Kana('-', '\'')
        keyboard.type("ra")
        keyboard.press(key)
        assertEquals("らー", keyboard.composed())

        keyboard.press(KeyAction.Delete)
        keyboard.press(KeyAction.Delete)
        keyboard.type("n")
        keyboard.press(key, KeyboardLayouts.ACTION_LONG_PRESS)
        keyboard.type("a")

        assertEquals("んあ", keyboard.composed())
    }

    @Test
    fun theMissingDictionaryIsMentionedOnceAndKanaStillCompose() {
        val keyboard = japanese()

        keyboard.type("ka")

        assertEquals("か", keyboard.composed())
        assertTrue(settingsPreferences().getBoolean("input.japanese_dictionary_hinted", false))
    }

    @Test
    fun theBottomRowMarksAreJapaneseAndFinishTheComposition() {
        val keyboard = japanese()

        keyboard.press(KeyAction.Punctuation(','))
        keyboard.type("ka")
        keyboard.press(KeyAction.Punctuation('.'))

        assertEquals("、か。", keyboard.screen)
    }

    private fun ServiceHarness.holdAndPick(action: KeyAction, wanted: String): List<String> {
        val keyboard = keyboardView
        keyboard.measure(
            View.MeasureSpec.makeMeasureSpec(411, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        keyboard.layout(0, 0, keyboard.measuredWidth, keyboard.measuredHeight)
        fun field(name: String) = KeyboardView::class.java.getDeclaredField(name)
            .also { it.isAccessible = true }
            .get(keyboard) as List<*>
        val rows = keyboard.shownLayout.rows()
        val row = rows.indexOfFirst { keys -> keys.any { it.action == action } }
        val column = rows[row].indexOfFirst { it.action == action }
        val cell = (field("keyRects")[row] as List<*>)[column] as RectF
        fun touch(event: Int) {
            val sent = MotionEvent.obtain(0, 0, event, cell.centerX(), cell.centerY(), 0)
            keyboard.onTouchEvent(sent)
            sent.recycle()
        }
        touch(MotionEvent.ACTION_DOWN)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1000))
        fun popupField(name: String) = KeyPopup::class.java.getDeclaredField(name).also { it.isAccessible = true }
        val shown = (popupField("altItems").get(keyPopup) as Array<*>).map { it as String }
        popupField("altFocused").setInt(keyPopup, shown.indexOf(wanted))
        touch(MotionEvent.ACTION_UP)
        return shown
    }

    @Test
    fun holdingEitherBottomRowMarkOffersTheOtherJapaneseMarks() {
        for (held in listOf(',', '.')) {
            val keyboard = japanese()

            val offered = keyboard.holdAndPick(KeyAction.Punctuation(held), "・")

            assertEquals(listOf("？", "！", "「", "」", "・", "〜"), offered)
            assertEquals("・", keyboard.screen)
        }
    }

    @Test
    fun holdingTheLanguageKeyPicksOneOfTheThreeLanguages() {
        val keyboard = ServiceHarness()
        keyboard.type("ni")

        keyboard.press(KeyAction.Language, KeyboardLayouts.ACTION_LONG_PRESS)

        val names = listOf(
            R.string.language_chinese,
            R.string.language_japanese,
            R.string.language_english,
            R.string.language_other_keyboard
        ).map(application::getString)
        assertEquals(names, keyboard.menu())
        keyboard.choose(application.getString(R.string.language_japanese))
        assertEquals(MsimeEngine.MODE_JAPANESE, keyboard.languageMode)
        assertFalse(keyboard.engine.composing())
        assertEquals("日", keyboard.keyboardView.languageBadge)

        keyboard.press(KeyAction.Language, KeyboardLayouts.ACTION_LONG_PRESS)
        keyboard.choose(application.getString(R.string.language_english))
        assertEquals(MsimeEngine.MODE_ENGLISH, keyboard.languageMode)
        assertEquals("En", keyboard.keyboardView.languageBadge)

        keyboard.press(KeyAction.Language, KeyboardLayouts.ACTION_LONG_PRESS)
        keyboard.choose(application.getString(R.string.language_chinese))
        assertEquals(MsimeEngine.MODE_CHINESE, keyboard.languageMode)
        assertEquals("中", keyboard.keyboardView.languageBadge)
    }

    @Test
    fun theLanguageKeyNamesTheLanguageItSwitchedTo() {
        val keyboard = japanese()
        assertEquals("日", keyboard.keyboardView.languageBadge)

        keyboard.press(KeyAction.Language)

        assertEquals("En", keyboard.keyboardView.languageBadge)
    }

    private fun jis(): ServiceHarness {
        settingsPreferences().edit().putInt("input.japanese_schema", 1).commit()
        return japanese()
    }

    @Test
    fun jisKeysTypeKanaAndTheSoundMarkJoinsTheKanaBefore() {
        val keyboard = jis()

        keyboard.press(KeyAction.Kana('た', 'た'))
        keyboard.press(KeyAction.Kana('゛', '゛'))

        assertEquals("だ", keyboard.composed())
    }

    @Test
    fun shiftAndHoldingGiveTheSecondFaceOfAJisKey() {
        val keyboard = jis()
        val key = KeyAction.Kana('つ', 'っ')

        keyboard.press(KeyAction.Shift)
        keyboard.press(key)
        keyboard.press(key)
        keyboard.press(key, KeyboardLayouts.ACTION_LONG_PRESS)

        assertEquals("っつっ", keyboard.composed())
    }

    @Test
    fun aMarkOnAJisKeyFinishesTheComposition() {
        val keyboard = jis()

        keyboard.press(KeyAction.Kana('か', 'か'))
        keyboard.press(KeyAction.Kana('ね', '、'), KeyboardLayouts.ACTION_LONG_PRESS)
        keyboard.press(KeyAction.Kana('せ', '「'), KeyboardLayouts.ACTION_LONG_PRESS)

        assertTrue(keyboard.screen.startsWith("か、「"))
    }

    @Test
    fun theJapaneseSettingsReachTheEngine() {
        settingsPreferences().edit()
            .putBoolean("input.japanese_edit_by_kana", false)
            .putBoolean("utility.r_mode", false)
            .commit()
        val keyboard = japanese()

        keyboard.type("sya")
        keyboard.press(KeyAction.Delete)
        assertEquals("sy", keyboard.composed())

        keyboard.press(KeyAction.Delete)
        keyboard.press(KeyAction.Delete)
        keyboard.type("Rka")
        assertEquals("rka", keyboard.composed().lowercase())
    }

    @Test
    fun aChangedJapanesePreeditStyleShowsInTheComposition() {
        settingsPreferences().edit().putInt("input.japanese_inline_style", 0).commit()
        val keyboard = japanese()

        keyboard.type("kitte")

        assertEquals("kitte", keyboard.composed())
    }

    private fun View.card(title: String): View? {
        if (this !is ViewGroup) return null
        val children = (0 until childCount).map { getChildAt(it) }
        if (isClickable && children.any { it is TextView && it.text.toString() == title }) return this
        return children.firstNotNullOfOrNull { it.card(title) }
    }

    private fun ServiceHarness.confirmsWithoutSendingEnter(expected: String) {
        press(KeyAction.Enter)

        assertEquals(listOf(expected), committed)
        assertFalse(edits.contains("key ${KeyEvent.KEYCODE_ENTER}"))

        press(KeyAction.Enter)

        assertTrue(edits.contains("key ${KeyEvent.KEYCODE_ENTER}"))
    }

    private fun temporaryJapanese(keepCapitals: Boolean) {
        settingsPreferences().edit()
            .putBoolean(SettingKeys.UtilityRMode.STORAGE, true)
            .putBoolean(SettingKeys.AndroidUppercaseLiteral.STORAGE, keepCapitals)
            .commit()
    }

    private fun ServiceHarness.hardware(code: Int) {
        service.onKeyDown(code, KeyEvent(KeyEvent.ACTION_DOWN, code))
        service.onKeyUp(code, KeyEvent(KeyEvent.ACTION_UP, code))
    }

    private fun markAfterMovingLeft(times: Int): String {
        RuntimeEnvironment.setQualifiers("+keysexposed-qwerty")
        val keyboard = japanese()
        "sakana".forEach { keyboard.hardware(KeyEvent.KEYCODE_A + (it - 'a')) }
        repeat(times) { keyboard.hardware(KeyEvent.KEYCODE_DPAD_LEFT) }
        keyboard.hardware(KeyEvent.KEYCODE_PERIOD)
        return keyboard.committed.joinToString("")
    }

    @Test
    fun enterInAFieldThatMustNotLearnStillCommitsTheTypedLetters() {
        val keyboard = japanese()
        val info = EditorInfo().also {
            it.inputType = InputType.TYPE_CLASS_TEXT
            it.imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        }
        keyboard.service.onStartInput(info, false)
        keyboard.service.onStartInputView(info, false)
        keyboard.type("sakana")

        keyboard.confirmsWithoutSendingEnter("sakana")
    }

    @Test
    fun enterOnATemporaryJapaneseCompositionOnlyConfirmsIt() {
        temporaryJapanese(keepCapitals = false)
        val keyboard = ServiceHarness()
        keyboard.type("Rka")

        keyboard.confirmsWithoutSendingEnter("Rka")
    }

    @Test
    fun aCapitalRStaysAsTypedWhileCapitalsAreKept() {
        temporaryJapanese(keepCapitals = true)
        val keyboard = ServiceHarness()
        keyboard.type("Rka")
        keyboard.press(KeyAction.Space)

        assertEquals(listOf("Rka"), keyboard.committed)
    }

    @Test
    fun temporaryJapaneseIsStillOpenedFromTheQuickModeMenu() {
        temporaryJapanese(keepCapitals = true)
        val keyboard = ServiceHarness()
        val modes = keyboard.service.quickModes
        val menu = MenuPanel(application)
        modes.menuItem(menu)!!.action()
        menu.card("临时日语 R")!!.performClick()
        keyboard.type("ka")
        keyboard.press(KeyAction.Space)

        assertEquals(listOf("か"), keyboard.committed)
    }

    @Test
    fun aCapitalRStartsAnOrdinaryWordUnlessTheModeIsSwitchedOn() {
        val keyboard = ServiceHarness()
        keyboard.type("React")
        keyboard.press(KeyAction.Space)
        assertEquals(listOf("React"), keyboard.committed)
    }

    @Test
    fun theLongVowelSymbolJoinsAJapaneseComposition() {
        val keyboard = japanese()
        keyboard.type("ra")
        keyboard.press(KeyAction.Literal("-"))
        assertEquals(emptyList<String>(), keyboard.committed)
        keyboard.press(KeyAction.Enter)
        assertEquals(listOf("ra-"), keyboard.committed)
    }

    @Test
    fun aHardwareFunctionKeyCommitsTheWholeCompositionAsKatakana() {
        RuntimeEnvironment.setQualifiers("+keysexposed-qwerty")
        val keyboard = japanese()
        "sakana".forEach { keyboard.hardware(KeyEvent.KEYCODE_A + (it - 'a')) }

        keyboard.hardware(KeyEvent.KEYCODE_F7)

        assertEquals(listOf("サカナ"), keyboard.committed)
    }

    @Test
    fun hardwareArrowAndDeleteKeysEditInsideTheComposition() {
        RuntimeEnvironment.setQualifiers("+keysexposed-qwerty")
        val keyboard = japanese()
        "sakana".forEach { keyboard.hardware(KeyEvent.KEYCODE_A + (it - 'a')) }

        keyboard.hardware(KeyEvent.KEYCODE_DPAD_LEFT)
        keyboard.hardware(KeyEvent.KEYCODE_FORWARD_DEL)
        keyboard.hardware(KeyEvent.KEYCODE_F7)

        assertEquals(listOf("サカ"), keyboard.committed)
    }

    @Test
    fun aMarkAfterStepsBackInsideTheWordStillConvertsAllOfIt() {
        assertEquals("さかな。", markAfterMovingLeft(1))
    }

    @Test
    fun aMarkWithTheCaretAtTheFrontStillConvertsAllOfTheWord() {
        assertEquals("さかな。", markAfterMovingLeft(3))
    }
}
