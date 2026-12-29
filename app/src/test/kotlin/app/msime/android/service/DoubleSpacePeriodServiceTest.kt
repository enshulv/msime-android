/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.os.SystemClock
import android.text.InputType
import app.msime.android.editor.Editors
import app.msime.android.editor.Framework
import app.msime.android.editor.TextEditorModel
import app.msime.android.keyboard.KeyAction
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock

private const val SWITCH = "android.double_space_period"

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DoubleSpacePeriodServiceTest {
    private fun on(english: Boolean = false) {
        settingsPreferences().edit().putBoolean(SWITCH, true).putBoolean("english_mode", english).commit()
    }

    private fun ServiceHarness.space(times: Int = 1) = repeat(times) { press(KeyAction.Space) }

    private fun TextEditorModel.settled(): String {
        settle()
        return text
    }

    private fun field(type: Int = InputType.TYPE_CLASS_TEXT, initial: String = "") =
        TextEditorModel(Framework.SYSTEM, type).also {
            if (initial.isNotEmpty()) {
                it.replace(initial)
                it.tap(initial.length)
            }
        }

    @Test
    fun isOffUntilSwitchedOn() {
        val field = field(initial = "好")
        val keyboard = ServiceHarness(field)
        keyboard.space(2)
        assertEquals("好  ", field.settled())
    }

    @Test
    fun aSecondSpaceAfterChineseTextTypesTheChinesePeriod() {
        on()
        val field = field()
        val keyboard = ServiceHarness(field)
        keyboard.type("nihao")
        keyboard.space()
        keyboard.space(2)
        assertEquals("你好。", field.settled())
    }

    @Test
    fun aSecondSpaceAfterAnEnglishWordTypesPeriodAndSpace() {
        on(english = true)
        val field = field()
        val keyboard = ServiceHarness(field)
        keyboard.type("hi")
        keyboard.space(2)
        assertEquals("hi. ", field.settled())
    }

    @Test
    fun oneDeleteBringsBothSpacesBackAndTheNextOneDeletesOneSpace() {
        on()
        val field = field(initial = "好")
        val keyboard = ServiceHarness(field)
        keyboard.space(2)
        keyboard.press(KeyAction.Delete)
        assertEquals("好  ", field.settled())
        keyboard.press(KeyAction.Delete)
        assertEquals("好 ", field.settled())
    }

    @Test
    fun aThirdSpaceAfterThePeriodIsAnOrdinarySpace() {
        on()
        val field = field(initial = "好")
        val keyboard = ServiceHarness(field)
        keyboard.space(3)
        assertEquals("好。 ", field.settled())
    }

    @Test
    fun aSlowSecondSpaceStaysASpace() {
        on()
        val field = field(initial = "好")
        val keyboard = ServiceHarness(field)
        keyboard.space()
        ShadowSystemClock.advanceBy(Duration.ofMillis(2000))
        keyboard.space()
        assertEquals("好  ", field.settled())
    }

    @Test
    fun aKeyBetweenTheSpacesKeepsThemSpaces() {
        on(english = true)
        val field = field(initial = "a")
        val keyboard = ServiceHarness(field)
        keyboard.space()
        keyboard.press(KeyAction.Shift)
        keyboard.space()
        assertEquals("a  ", field.settled())
    }

    @Test
    fun movingTheCursorBetweenTheSpacesKeepsThemSpaces() {
        on()
        val field = field(initial = "好 啊 ")
        val keyboard = ServiceHarness(field)
        keyboard.tapAt(1)
        keyboard.space()
        field.settle()
        keyboard.tapAt(5)
        keyboard.space()
        assertEquals("好  啊  ", field.settled())
    }

    @Test
    fun aSpaceThatDoesNotFollowTextIsNeverAPeriod() {
        on()
        val field = field(initial = "好。")
        val keyboard = ServiceHarness(field)
        keyboard.space(2)
        assertEquals("好。  ", field.settled())
    }

    @Test
    fun fieldsThatWantWhatIsTypedKeepTwoSpaces() {
        on(english = true)
        val text = InputType.TYPE_CLASS_TEXT
        listOf(
            text or InputType.TYPE_TEXT_VARIATION_PASSWORD,
            text or InputType.TYPE_TEXT_VARIATION_URI,
            text or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            text or InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
            text or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        ).forEach { type ->
            val field = field(type, initial = "a")
            val keyboard = ServiceHarness(field)
            keyboard.space(2)
            assertEquals("type $type", "a  ", field.settled())
            keyboard.retire()
        }
    }

    @Test
    fun theDeleteAfterAPeriodTheUserTypedPastDeletesNormally() {
        on()
        val field = Editors.direct("好")
        val keyboard = ServiceHarness(field)
        keyboard.space(2)
        keyboard.press(KeyAction.Punctuation(','))
        keyboard.press(KeyAction.Delete)
        assertEquals("好。|", field.marked)
    }
}
