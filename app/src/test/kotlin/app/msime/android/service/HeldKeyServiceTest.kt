/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.graphics.RectF
import android.os.Looper
import android.text.InputType
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import app.msime.android.R
import app.msime.android.core.AssetInstaller
import app.msime.android.core.MenuPanel
import app.msime.android.data.GlyphFilter
import app.msime.android.keyboard.KeyAction
import app.msime.android.keyboard.KeyboardLayout
import app.msime.android.keyboard.KeyboardView
import app.msime.android.settings.ChineseScheme
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

private const val PAST_THE_DELAY = 600L
private const val MICROSOFT_SHUANGPIN = 3

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-420dpi")
class HeldKeyServiceTest {
    @Before
    fun drawEveryGlyph() {
        GlyphFilter.glyphs = { true }
    }

    @After
    fun askTheDeviceAgain() {
        GlyphFilter.glyphs = GlyphFilter.deviceGlyphs
    }

    private fun ServiceHarness.cells(): List<List<RectF>> {
        val view = keyboardView
        view.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
        val rects = KeyboardView::class.java.getDeclaredField("keyRects").also { it.isAccessible = true }.get(view)
        return (rects as List<*>).map { row -> (row as List<*>).map { it as RectF } }
    }

    private fun ServiceHarness.touch(wanted: KeyAction, millis: Long) {
        val cells = cells()
        val rows = keyboardView.shownLayout.rows()
        val row = rows.indexOfFirst { keys -> keys.any { it.action == wanted } }
        val rect = cells[row][rows[row].indexOfFirst { it.action == wanted }]
        fun send(action: Int) {
            val event = MotionEvent.obtain(0L, 0L, action, rect.centerX(), rect.centerY(), 0)
            keyboardView.dispatchTouchEvent(event)
            event.recycle()
        }
        send(MotionEvent.ACTION_DOWN)
        shadowOf(Looper.getMainLooper()).idleFor(millis, TimeUnit.MILLISECONDS)
        send(MotionEvent.ACTION_UP)
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun ServiceHarness.outcome(): String {
        val shift = KeyboardView::class.java.getDeclaredField("shiftActive").also { it.isAccessible = true }
        val root = keyboardView.rootView
        return "screen=$screen raw=${engine.raw()} layout=${keyboardView.shownLayout.hashCode()} " +
            "shift=${shift.get(keyboardView)} panel=${root.findViewById<View>(R.id.panel_container).visibility}"
    }

    private fun assertHoldIsATap(key: KeyAction, prepare: () -> ServiceHarness) {
        fun after(millis: Long): Pair<String, String> {
            val keyboard = prepare()
            val before = keyboard.outcome()
            keyboard.touch(key, millis)
            val result = before to keyboard.outcome()
            keyboard.retire()
            return result
        }
        val (before, tapped) = after(10L)
        assertNotEquals("a tap on $key does nothing here", before, tapped)
        assertEquals("$key", tapped, after(PAST_THE_DELAY).second)
    }

    private fun chosen(keyboardType: Int, scheme: ChineseScheme? = null): () -> ServiceHarness = {
        settingsPreferences().edit().clear()
            .putInt(SettingKeys.AndroidKeyboardType.STORAGE, keyboardType)
            .apply { if (scheme != null) putInt(SettingKeys.InputSchema.STORAGE, scheme.stored) }
            .commit()
        ServiceHarness()
    }

    private fun View.card(title: String): View? {
        if (this !is ViewGroup) return null
        val children = (0 until childCount).map { getChildAt(it) }
        if (isClickable && children.any { it is TextView && it.text.toString() == title }) return this
        return children.firstNotNullOfOrNull { it.card(title) }
    }

    private fun quickMode(title: String): ServiceHarness {
        val keyboard = ServiceHarness()
        val menu = MenuPanel(RuntimeEnvironment.getApplication())
        keyboard.service.quickModes.menuItem(menu)!!.action()
        menu.card(title)!!.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        return keyboard
    }

    private val numberMode = { quickMode("数字与算式 V") }

    private val dateMode = { quickMode("日期时间 T") }

    @Test
    fun heldDigitsAndOperatorsOfTheNumberModeAreTyped() {
        val keyboard = numberMode()

        "1+2".forEach { keyboard.touch(KeyAction.Code(it), PAST_THE_DELAY) }
        keyboard.touch(KeyAction.Space, 10L)

        assertEquals(listOf("3"), keyboard.committed)
    }

    @Test
    fun aHeldDigitOfTheDateModeIsTyped() = assertHoldIsATap(KeyAction.Code('1'), dateMode)

    @Test
    fun theHeldLettersKeyOfTheDateModeSwitches() = assertHoldIsATap(KeyAction.ModeLetters, dateMode)

    @Test
    fun theHeldLettersKeyOfAFieldKeypadSwitches() =
        assertHoldIsATap(KeyAction.ModeLetters) { ServiceHarness(InputType.TYPE_CLASS_NUMBER) }

    @Test
    fun theHeldNineKeyZeroTypesAZero() = assertHoldIsATap(KeyAction.Digit('0'), chosen(SettingsStore.KEYBOARD_9))

    @Test
    fun theHeldNineKeyZeroAfterAMarkTypesAsATapDoes() = assertHoldIsATap(KeyAction.Digit('0')) {
        chosen(SettingsStore.KEYBOARD_9)().also { it.press(KeyAction.Digit('1')) }
    }

    @Test
    fun aHeldLetterGroupIsTyped() = assertHoldIsATap(KeyAction.Group("qw"), chosen(SettingsStore.KEYBOARD_14))

    @Test
    fun theHeldSeparatorSplitsTheSpelling() = assertHoldIsATap(KeyAction.Separator) {
        chosen(SettingsStore.KEYBOARD_14)().also { it.press(KeyAction.Group("qw")) }
    }

    @Test
    fun aHeldZhuyinKeyIsTyped() =
        assertHoldIsATap(KeyAction.Zhuyin('1'), chosen(SettingsStore.KEYBOARD_26, ChineseScheme.ZHUYIN))

    @Test
    fun theHeldShiftKeySwitchesTheCase() {
        val english = {
            chosen(SettingsStore.KEYBOARD_26)().also { it.press(KeyAction.Language) }
        }
        assertHoldIsATap(KeyAction.Shift, english)
    }

    @Test
    fun theHeldSymbolsKeyOpensTheSymbols() {
        settingsPreferences().edit().putString(SettingKeys.AndroidSymbolNumberKeys.STORAGE, "separate").commit()
        assertHoldIsATap(KeyAction.Symbols) { ServiceHarness() }
    }

    @Test
    fun theSpaceOfAFieldKeypadHeldWhileTheDictionaryLoadsIsTyped() {
        lateinit var keyboard: ServiceHarness
        synchronized(AssetInstaller) {
            keyboard = ServiceHarness(InputType.TYPE_CLASS_NUMBER, awaitLoad = false)
            keyboard.touch(KeyAction.Space, PAST_THE_DELAY)
        }
        assertEquals(" ", keyboard.screen)
    }

    @Test
    fun aLetterHeldWhileTheDictionaryLoadsIsKept() {
        fun typed(keyboard: ServiceHarness) {
            keyboard.type("n")
            keyboard.touch(KeyAction.Letter('a'), PAST_THE_DELAY)
        }
        val loaded = ServiceHarness()
        typed(loaded)
        val expected = loaded.screen
        loaded.retire()
        lateinit var keyboard: ServiceHarness
        synchronized(AssetInstaller) {
            keyboard = ServiceHarness(awaitLoad = false)
            typed(keyboard)
        }
        Thread.getAllStackTraces().keys.filter { it.name == "msime-init" }.forEach { it.join(30_000) }
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(expected, expected.endsWith("@"))
        assertEquals(expected, keyboard.screen)
    }

    @Test
    fun theHeldSemicolonAfterAMarkTypesAsATapDoes() = assertHoldIsATap(KeyAction.Punctuation(';')) {
        settingsPreferences().edit().clear()
            .putInt(SettingKeys.InputSchema.STORAGE, ChineseScheme.SHUANGPIN.stored)
            .putInt("shuangpin_scheme", MICROSOFT_SHUANGPIN)
            .commit()
        ServiceHarness().also {
            it.press(KeyAction.Punctuation(';'))
            it.press(KeyAction.Space)
        }
    }

    @Test
    fun theQuickModeKeyboardsHaveTheRowsOfTheLetterKeyboard() {
        val letters = ServiceHarness().cells().first().first().height()
        listOf(numberMode, dateMode).forEach { open ->
            val keyboard = open()
            assertEquals(letters, keyboard.cells().first().first().height(), 1f)
            keyboard.retire()
        }
        assertEquals(6 * 50f + 5 * 12f, KeyboardLayout.NUMBERS.heightDp, 0f)
    }
}
