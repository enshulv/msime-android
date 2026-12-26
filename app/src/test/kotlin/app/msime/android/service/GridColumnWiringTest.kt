package app.msime.android.service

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
    private fun nineKeys(): ServiceHarness {
        settingsPreferences().edit()
            .putInt(SettingKeys.AndroidKeyboardType.STORAGE, SettingsStore.KEYBOARD_9)
            .commit()
        return ServiceHarness()
    }

    private val ServiceHarness.root: View
        get() {
            val field = service.javaClass.getDeclaredField("rootView").also { it.isAccessible = true }
            return field.get(service) as View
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
