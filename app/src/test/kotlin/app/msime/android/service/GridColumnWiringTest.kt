package app.msime.android.service

import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import app.msime.android.R
import app.msime.android.engine.gridCaret
import app.msime.android.keyboard.ColumnFrame
import app.msime.android.keyboard.ExpandedCandidateView
import app.msime.android.keyboard.KeyAction
import app.msime.android.keyboard.PreeditChip
import app.msime.android.keyboard.ReadingColumn
import app.msime.android.panels.UnifiedPanelView
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GridColumnWiringTest {
    private fun nineKeys(inputType: Int = InputType.TYPE_CLASS_TEXT): ServiceHarness {
        settingsPreferences().edit()
            .putInt(SettingKeys.AndroidKeyboardType.STORAGE, SettingsStore.KEYBOARD_9)
            .commit()
        return ServiceHarness(inputType)
    }

    private val ServiceHarness.root: View
        get() {
            return rootView
        }

    private fun ServiceHarness.digits(text: String) = text.forEach { press(KeyAction.Digit(it)) }

    private fun ServiceHarness.columnItems(): List<TextView> {
        val list = root.findViewById<ReadingColumn>(R.id.reading_column).getChildAt(0) as ViewGroup
        return (0 until list.childCount).map { list.getChildAt(it) as TextView }
    }

    private fun ServiceHarness.pick(label: String) = columnItems().first { it.text.toString() == label }.performClick()

    @Test
    fun theIdleColumnTypesPunctuation() {
        val keyboard = nineKeys()
        assertTrue(keyboard.root.findViewById<ColumnFrame>(R.id.keyboard_column).showsColumn)
        keyboard.pick("。")
        assertEquals(listOf("。"), keyboard.committed)
    }

    @Test
    fun choosingAReadingLocksIt() {
        val keyboard = nineKeys()
        keyboard.digits("64")
        keyboard.pick("ni")
        assertEquals("ni", keyboard.engine.preedit())
    }

    @Test
    fun retypeDropsTheWholeCompositionAndCommitsNothing() {
        val keyboard = nineKeys()
        keyboard.digits("64426")
        keyboard.press(KeyAction.Retype)
        assertFalse(keyboard.engine.composing())
        assertEquals("", keyboard.screen)
        assertEquals(emptyList<String>(), keyboard.committed)
    }

    @Test
    fun theSameKeyTypesANewlineWhenNothingIsSpelledInAMultiLineField() {
        val keyboard = nineKeys(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE)
        keyboard.press(KeyAction.Retype)
        assertEquals(listOf("\n"), keyboard.committed)
    }

    @Test
    fun theSameKeyOpensTheEmojiPanelInASingleLineField() {
        val keyboard = nineKeys()
        keyboard.press(KeyAction.Retype)
        assertEquals(emptyList<String>(), keyboard.committed)
        assertEquals(View.VISIBLE, ((keyboard.unified.view as UnifiedPanelView).parent as View).visibility)
    }

    @Test
    fun theZeroKeyTypesAZeroWhenIdleAndChoosesTheFirstCandidateWhileComposing() {
        val keyboard = nineKeys()
        keyboard.press(KeyAction.Digit('0'))
        keyboard.digits("64426")
        keyboard.press(KeyAction.Digit('0'))
        assertEquals(listOf("0", "你好"), keyboard.committed)
    }

    @Test
    fun theOneKeyDividesSyllablesWhileComposing() {
        val keyboard = nineKeys()
        keyboard.digits("641426")
        assertTrue(keyboard.engine.preedit(), "'" in keyboard.engine.preedit())
        assertEquals(emptyList<String>(), keyboard.committed)
        keyboard.press(KeyAction.Space)
        assertEquals(listOf("你好"), keyboard.committed)
    }

    @Test
    fun theSingleCharacterFilterNarrowsTheCandidates() {
        val keyboard = nineKeys()
        keyboard.digits("64426")
        keyboard.keys.onExpand()
        val expanded = keyboard.root.findViewById<ExpandedCandidateView>(R.id.expanded_container)
        assertEquals(false, expanded.singleCharacters)
        expanded.onSingleCharacters(true)
        assertEquals(true, expanded.singleCharacters)
        val offered = keyboard.engine.candidates().map { it.text }
        assertTrue(offered.toString(), offered.isNotEmpty() && offered.all { it.codePointCount(0, it.length) == 1 })
    }

    @Test
    fun tappingTheReadingLineMovesTheCaret() {
        val keyboard = nineKeys()
        keyboard.digits("64426")
        keyboard.root.findViewById<PreeditChip>(R.id.preedit_chip).onTap!!(2)
        assertEquals(2, keyboard.engine.gridCaret())
    }

    @Test
    fun theFullKeyboardHasNoColumn() {
        val keyboard = ServiceHarness()
        keyboard.type("ni")
        assertFalse(keyboard.root.findViewById<ColumnFrame>(R.id.keyboard_column).showsColumn)
    }

    @Test
    fun theGridSettingsReachTheEngine() {
        settingsPreferences().edit()
            .putBoolean(SettingKeys.AndroidNineKeyPrecise.STORAGE, true)
            .putBoolean(SettingKeys.AndroidGridHelpcode.STORAGE, true)
            .putBoolean(SettingKeys.AndroidQuanpinHelpcodeStrict.STORAGE, true)
            .commit()
        val engine = nineKeys().engine
        assertEquals(1, engine.getOptionByKey(SettingKeys.AndroidNineKeyPrecise.KEY))
        assertEquals(1, engine.getOptionByKey(SettingKeys.AndroidGridHelpcode.KEY))
        assertEquals(1, engine.getOptionByKey(SettingKeys.AndroidQuanpinHelpcodeStrict.KEY))
    }
}
