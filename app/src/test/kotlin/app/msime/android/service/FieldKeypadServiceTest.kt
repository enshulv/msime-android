/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.content.Context
import android.graphics.RectF
import android.os.Looper
import android.text.InputType
import android.view.MotionEvent
import android.view.View
import app.msime.android.R
import app.msime.android.keyboard.ColumnFrame
import app.msime.android.keyboard.KeyAction
import app.msime.android.keyboard.KeyboardLayout
import app.msime.android.keyboard.KeyboardView
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

private const val TEXT = InputType.TYPE_CLASS_TEXT
private const val NUMBER = InputType.TYPE_CLASS_NUMBER
private const val DECIMAL = NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
private const val SIGNED = NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED
private const val NUMBER_PASSWORD = NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
private const val PHONE = InputType.TYPE_CLASS_PHONE
private const val DATE = InputType.TYPE_CLASS_DATETIME or InputType.TYPE_DATETIME_VARIATION_DATE
private const val TIME = InputType.TYPE_CLASS_DATETIME or InputType.TYPE_DATETIME_VARIATION_TIME

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-420dpi")
class FieldKeypadServiceTest {
    private val ServiceHarness.layout get() = keyboardView.shownLayout

    private fun ServiceHarness.restartField(type: Int) {
        val info = android.view.inputmethod.EditorInfo().also { it.inputType = type }
        android.inputmethodservice.InputMethodService::class.java.getDeclaredField("mInputEditorInfo")
            .also { it.isAccessible = true }.set(service, info)
        service.onStartInput(info, true)
        service.onStartInputView(info, true)
    }

    private fun ServiceHarness.directKeys(): String = layout.rows().flatten()
        .mapNotNull { (it.action as? KeyAction.Direct)?.char }.sorted().joinToString("")

    private fun ServiceHarness.actions() = layout.rows().flatten().map { it.action }

    private fun ServiceHarness.tap(chars: String) = chars.forEach { press(KeyAction.Direct(it)) }

    private fun assertKeypad(type: Int, expected: KeyboardLayout, chars: String) {
        val keyboard = ServiceHarness(type)
        assertSame(expected, keyboard.layout)
        assertEquals(chars.toList().sorted().joinToString(""), keyboard.directKeys())
        listOf(KeyAction.Delete, KeyAction.Space, KeyAction.Enter, KeyAction.ModeLetters).forEach {
            assertTrue("$it", it in keyboard.actions())
        }
    }

    @Test
    fun aNumberFieldShowsTheNumberKeypad() = assertKeypad(NUMBER, KeyboardLayout.FIELD_NUMBER, "0123456789.-")

    @Test
    fun aDecimalFieldShowsTheNumberKeypad() = assertKeypad(DECIMAL, KeyboardLayout.FIELD_NUMBER, "0123456789.-")

    @Test
    fun aSignedFieldShowsTheNumberKeypad() = assertKeypad(SIGNED, KeyboardLayout.FIELD_NUMBER, "0123456789.-")

    @Test
    fun aNumberPasswordFieldShowsTheNumberKeypad() =
        assertKeypad(NUMBER_PASSWORD, KeyboardLayout.FIELD_NUMBER, "0123456789.-")

    @Test
    fun aPhoneFieldAlsoHasPlusStarAndHash() = assertKeypad(PHONE, KeyboardLayout.FIELD_PHONE, "0123456789.-+*#")

    @Test
    fun aDateFieldAlsoHasSlashAndColon() = assertKeypad(DATE, KeyboardLayout.FIELD_DATETIME, "0123456789.-/:,")

    @Test
    fun aTimeFieldSharesTheDateKeypad() = assertKeypad(TIME, KeyboardLayout.FIELD_DATETIME, "0123456789.-/:,")

    @Test
    fun aTextFieldKeepsTheUsualKeyboard() = assertSame(KeyboardLayout.QWERTY, ServiceHarness(TEXT).layout)

    @Test
    fun keypadKeysGoStraightToTheEditor() {
        val keyboard = ServiceHarness(DECIMAL)
        keyboard.tap("12.5")
        assertEquals(listOf("1", "2", ".", "5"), keyboard.committed)
        assertFalse(keyboard.engine.composing())
        assertTrue(keyboard.engine.candidates().isEmpty())
    }

    @Test
    fun keypadPunctuationStaysHalfWidthWhileTheLanguageIsChinese() {
        val keyboard = ServiceHarness(PHONE)
        keyboard.tap("+*#-.")
        assertEquals(listOf("+", "*", "#", "-", "."), keyboard.committed)
    }

    @Test
    fun spaceOnTheKeypadIsAPlainSpace() {
        val keyboard = ServiceHarness(NUMBER)
        keyboard.tap("1")
        keyboard.press(KeyAction.Space)
        keyboard.tap("2")
        assertEquals(listOf("1", " ", "2"), keyboard.committed)
    }

    @Test
    fun theLettersKeyBringsBackTheUsualKeyboardUntilTheFieldIsEnteredAgain() {
        val keyboard = ServiceHarness(NUMBER)
        keyboard.press(KeyAction.ModeLetters)
        assertSame(KeyboardLayout.QWERTY, keyboard.layout)
        keyboard.restartField(NUMBER)
        assertSame(KeyboardLayout.QWERTY, keyboard.layout)
        keyboard.restartField(NUMBER_PASSWORD)
        assertSame(KeyboardLayout.QWERTY, keyboard.layout)
        keyboard.enterField(NUMBER)
        assertSame(KeyboardLayout.FIELD_NUMBER, keyboard.layout)
    }

    private fun ServiceHarness.hold(char: Char, millis: Long) {
        val view = keyboardView
        view.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
        val rects = KeyboardView::class.java.getDeclaredField("keyRects").also { it.isAccessible = true }.get(view)
        val rows = layout.rows()
        val row = rows.indexOfFirst { keys -> keys.any { it.action == KeyAction.Direct(char) } }
        val column = rows[row].indexOfFirst { it.action == KeyAction.Direct(char) }
        val rect = ((rects as List<*>)[row] as List<*>)[column] as RectF
        fun touch(action: Int) {
            val event = MotionEvent.obtain(0L, 0L, action, rect.centerX(), rect.centerY(), 0)
            view.dispatchTouchEvent(event)
            event.recycle()
        }
        touch(MotionEvent.ACTION_DOWN)
        shadowOf(Looper.getMainLooper()).idleFor(millis, TimeUnit.MILLISECONDS)
        touch(MotionEvent.ACTION_UP)
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun assertHeldKeysAreTyped(type: Int, delay: Int, chars: String) {
        settingsPreferences().edit().putInt(SettingKeys.AndroidLongPressDelay.STORAGE, delay).commit()
        val keyboard = ServiceHarness(type)
        chars.forEach { keyboard.hold(it, delay + 50L) }
        assertEquals(chars.map { it.toString() }, keyboard.committed)
    }

    @Test
    fun aNumberKeyHeldPastTheShortestDelayIsStillTyped() = assertHeldKeysAreTyped(DECIMAL, 150, "7.-")

    @Test
    fun aPhoneSymbolHeldPastTheUsualDelayIsStillTyped() = assertHeldKeysAreTyped(PHONE, 300, "7+*#")

    @Test
    fun aNumberPasswordKeyHeldPastTheDelayIsStillTyped() = assertHeldKeysAreTyped(NUMBER_PASSWORD, 300, "42")

    @Test
    fun theReadingColumnIsThereAsSoonAsTheLettersKeyBringsBackTheNineKeys() {
        settingsPreferences().edit()
            .putInt(SettingKeys.AndroidKeyboardType.STORAGE, SettingsStore.KEYBOARD_9)
            .commit()
        val keyboard = ServiceHarness(NUMBER)
        val column = keyboard.rootView.findViewById<ColumnFrame>(R.id.keyboard_column)
        assertFalse(column.showsColumn)
        keyboard.press(KeyAction.ModeLetters)
        assertTrue(column.showsColumn)
    }

    @Test
    fun aFieldThatRestartsAsAnotherKindIsJudgedAgain() {
        val keyboard = ServiceHarness(NUMBER)
        keyboard.press(KeyAction.ModeLetters)
        keyboard.restartField(PHONE)
        assertSame(KeyboardLayout.FIELD_PHONE, keyboard.layout)
        keyboard.restartField(TEXT)
        assertSame(KeyboardLayout.QWERTY, keyboard.layout)
    }

    @Test
    fun leavingTheKeypadRestoresTheChosenKeyboardAndLanguageWithoutWritingSettings() {
        val keyboard = ServiceHarness()
        SettingsStore(keyboard.service).setKeyboardType(SettingsStore.KEYBOARD_9)
        keyboard.enterField(TEXT)
        assertSame(KeyboardLayout.NINE_KEY, keyboard.layout)
        keyboard.press(KeyAction.Language)
        keyboard.enterField(TEXT)
        val layout = keyboard.layout
        val mode = keyboard.languageMode
        val prefs = keyboard.service.getSharedPreferences(SettingsStore.PREFS, Context.MODE_PRIVATE)
        val stored = HashMap(prefs.all)

        keyboard.enterField(NUMBER)
        assertSame(KeyboardLayout.FIELD_NUMBER, keyboard.layout)
        keyboard.tap("7")
        keyboard.enterField(TEXT)

        assertSame(layout, keyboard.layout)
        assertEquals(mode, keyboard.languageMode)
        assertEquals(stored, HashMap(prefs.all))
    }

    @Test
    fun aHalfTypedWordIsLeftTheSameWayForANumberFieldAsForAnyOtherField() {
        fun leavingFor(type: Int): Pair<String, List<String>> {
            val keyboard = ServiceHarness()
            keyboard.type("nihao")
            keyboard.enterField(type)
            assertFalse(keyboard.engine.composing())
            return keyboard.screen to keyboard.committed
        }
        val other = leavingFor(TEXT)
        assertEquals(other, leavingFor(NUMBER))
    }
}
