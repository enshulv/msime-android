/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.graphics.RectF
import android.os.Looper
import android.text.InputType
import android.view.MotionEvent
import android.view.View
import app.msime.android.editor.Editors
import app.msime.android.keyboard.KeyAction
import app.msime.android.keyboard.KeyPopup
import app.msime.android.keyboard.KeyboardLayouts
import app.msime.android.keyboard.KeyboardView
import app.msime.android.settings.SettingKeys
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h800dp-mdpi")
class LongPressMarkTest {
    private fun field(owner: Any, name: String): Any? = owner.javaClass.getDeclaredField(name)
        .also { it.isAccessible = true }
        .get(owner)

    private fun ServiceHarness.keyboard(): KeyboardView = keyboardView

    private fun ServiceHarness.hold(letter: Char, choice: Int): List<String> {
        val keyboard = keyboard()
        keyboard.measure(
            View.MeasureSpec.makeMeasureSpec(411, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        keyboard.layout(0, 0, keyboard.measuredWidth, keyboard.measuredHeight)
        val rows = (field(keyboard, "rows") as List<*>).map { it as List<*> }
        val wanted = KeyAction.Letter(letter)
        val row = rows.indexOfFirst { line -> line.any { (it as KeyboardLayouts.Key).action == wanted } }
        val column = rows[row].indexOfFirst { (it as KeyboardLayouts.Key).action == wanted }
        val cell = ((field(keyboard, "keyRects") as List<*>)[row] as List<*>)[column] as RectF
        fun touch(action: Int) {
            val event = MotionEvent.obtain(0, 0, action, cell.centerX(), cell.centerY(), 0)
            keyboard.onTouchEvent(event)
            event.recycle()
        }
        touch(MotionEvent.ACTION_DOWN)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1000))
        val popup = keyPopup
        val shown = (field(popup, "altItems") as Array<*>).map { it as String }
        KeyPopup::class.java.getDeclaredField("altFocused").also { it.isAccessible = true }.setInt(popup, choice)
        touch(MotionEvent.ACTION_UP)
        return shown
    }

    private fun ServiceHarness.pick(vararg holds: Pair<Char, Int>): String {
        holds.forEach { (letter, choice) -> hold(letter, choice) }
        return committed.joinToString("")
    }

    private fun brackets(harness: ServiceHarness) = harness.pick('k' to 2, 'l' to 2, 'm' to 2, 'z' to 2)

    private fun set(key: String, value: Any) {
        val editor = settingsPreferences().edit()
        if (value is Boolean) editor.putBoolean(key, value) else editor.putString(key, value as String)
        editor.commit()
    }

    @Test
    fun theLongPressMarksAreTypedInTheirChineseForms() = assertEquals("【】、‘", brackets(ServiceHarness()))

    @Test
    fun thePopupShowsWhatWillBeTyped() {
        assertEquals(listOf("（", "K", "【", "{"), ServiceHarness().hold('k', 0))
    }

    @Test
    fun aLetterHoldOffersTheMarkPrintedOnTheKey() {
        val harness = ServiceHarness()
        assertEquals(listOf("；", "B", "¡"), harness.hold('b', 0))
        assertEquals("；", harness.committed.joinToString(""))
    }

    private fun ServiceHarness.holdFullStop(wanted: String): List<String> {
        val keyboard = keyboard()
        keyboard.measure(
            View.MeasureSpec.makeMeasureSpec(411, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        keyboard.layout(0, 0, keyboard.measuredWidth, keyboard.measuredHeight)
        val rows = (field(keyboard, "rows") as List<*>).map { it as List<*> }
        val mark = KeyAction.Punctuation('.')
        val row = rows.indexOfFirst { line -> line.any { (it as KeyboardLayouts.Key).action == mark } }
        val column = rows[row].indexOfFirst { (it as KeyboardLayouts.Key).action == mark }
        val cell = ((field(keyboard, "keyRects") as List<*>)[row] as List<*>)[column] as RectF
        fun touch(action: Int) {
            val event = MotionEvent.obtain(0, 0, action, cell.centerX(), cell.centerY(), 0)
            keyboard.onTouchEvent(event)
            event.recycle()
        }
        touch(MotionEvent.ACTION_DOWN)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1000))
        val popup = keyPopup
        val shown = (field(popup, "altItems") as Array<*>).map { it as String }
        KeyPopup::class.java.getDeclaredField("altFocused").also { it.isAccessible = true }
            .setInt(popup, shown.indexOf(wanted))
        touch(MotionEvent.ACTION_UP)
        return shown
    }

    @Test
    fun holdingTheFullStopOffersOnlyMarksAsTheyWillBeTyped() {
        val harness = ServiceHarness()
        val offered = harness.holdFullStop("、")
        assertEquals(listOf("？", "！", "，", "、", "：", "；", "……", "——", "“”", "（", "）", "《"), offered)
        harness.holdFullStop("……")
        assertEquals("、……", harness.committed.joinToString(""))
        assertEquals(emptyList<String>(), harness.menu())
    }

    @Test
    fun withChinesePunctuationOffTheBubbleShowsAsciiMarks() {
        set(SettingKeys.AndroidChinesePunctuation.STORAGE, false)
        val harness = ServiceHarness()
        val offered = harness.holdFullStop("?")
        assertTrue(offered.toString(), "?" in offered && "、" !in offered)
        assertEquals("?", harness.committed.joinToString(""))
    }

    @Test
    fun withChinesePunctuationOffTheMarksStayAscii() {
        set(SettingKeys.AndroidChinesePunctuation.STORAGE, false)
        assertEquals("[]\\'", brackets(ServiceHarness()))
    }

    @Test
    fun aLockToEnglishPunctuationWinsOverTheSwitch() {
        set(SettingKeys.InputPunctuationLock.STORAGE, "english")
        val harness = ServiceHarness()
        assertEquals(listOf("(", "K", "[", "{"), harness.hold('k', 2))
        assertEquals("[", harness.committed.joinToString(""))
    }

    @Test
    fun fullWidthWidensTheMarks() {
        set(SettingKeys.AndroidChinesePunctuation.STORAGE, false)
        set(SettingKeys.AndroidFullWidth.STORAGE, true)
        assertEquals("［｛", ServiceHarness().pick('k' to 2, 'k' to 3))
    }

    @Test
    fun aHeldOpeningBracketBringsItsPartnerLikeThePressedKey() {
        set("opt_paired_punctuation", true)
        val field = Editors.direct()
        ServiceHarness(editor = field).hold('k', 2)
        assertEquals("【|】", field.marked)
    }

    @Test
    fun theDollarKeyAlsoOffersTheYuanSign() {
        val harness = ServiceHarness()
        assertEquals(listOf("$", "D", "ð", "￥"), harness.hold('d', 3))
        harness.hold('d', 0)
        assertEquals("￥$", harness.committed.joinToString(""))
    }

    @Test
    fun theBackquoteKeyAlsoOffersTheMiddleDot() {
        val harness = ServiceHarness()
        assertEquals(listOf("`", "Z", "‘", "ž", "ź", "ż", "·"), harness.hold('z', 6))
        assertEquals("·", harness.committed.joinToString(""))
    }

    @Test
    fun theEnglishKeyboardOffersNeitherOfThem() {
        val harness = ServiceHarness()
        harness.press(KeyAction.Language)
        assertEquals(listOf("$", "D", "ð"), harness.hold('d', 0))
        assertEquals(listOf("`", "Z", "'", "ž", "ź", "ż"), harness.hold('z', 0))
    }

    @Test
    fun theChinesePageOfTheSymbolPanelHasTheYuanSignAndTheMiddleDot() {
        val engine = ServiceHarness().engine
        val page = (0 until engine.symbolGroupCount()).first { engine.symbolGroupName(it) == "标点" }
        val items = engine.symbolGroupItems(page).toList()
        assertTrue(items.toString(), "￥" in items && "·" in items)
    }

    @Test
    fun theEnglishKeyboardTypesThemVerbatim() {
        val harness = ServiceHarness()
        harness.press(KeyAction.Language)
        assertEquals("[]\\'", brackets(harness))
    }

    @Test
    fun aPasswordFieldTypesThemVerbatim() {
        val password = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        assertEquals("[]\\'", brackets(ServiceHarness(password)))
    }

    @Test
    fun anAddressFieldTypesThemVerbatim() {
        val address = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        assertEquals("[]\\'", brackets(ServiceHarness(address)))
    }

    @Test
    fun whileComposingTheCandidateGoesFirstAndThenTheChineseMark() {
        val harness = ServiceHarness()
        harness.type("ni")
        assertEquals("你【", harness.pick('k' to 1))
    }
}
