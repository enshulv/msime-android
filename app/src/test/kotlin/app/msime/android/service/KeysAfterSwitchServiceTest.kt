/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.app.Activity
import android.graphics.RectF
import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import app.msime.android.R
import app.msime.android.editor.Editors
import app.msime.android.editor.TextEditorModel
import app.msime.android.keyboard.KeyAction
import app.msime.android.keyboard.KeyboardLayouts
import app.msime.android.keyboard.KeyboardView
import app.msime.android.panels.ToolbarView
import app.msime.android.settings.SettingKeys
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

private const val TIP = 30f
private const val PAD = 90f

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h800dp-mdpi")
class KeysAfterSwitchServiceTest {
    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun later(millis: Long) = shadowOf(Looper.getMainLooper()).idleFor(millis, TimeUnit.MILLISECONDS)

    private fun View.all(): List<View> = listOf(this) +
        (this as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { g.getChildAt(it).all() } }.orEmpty()

    private fun ServiceHarness.named(root: View, name: String): View =
        root.all().first { it.contentDescription?.toString()?.substringBefore('，') == name }

    private fun ServiceHarness.putOnScreen() {
        Robolectric.buildActivity(Activity::class.java).setup().visible().get().setContentView(rootView)
        idle()
    }

    private fun ServiceHarness.hardware(code: Int) {
        service.onKeyDown(code, KeyEvent(0, 0, KeyEvent.ACTION_DOWN, code, 0))
        service.onKeyUp(code, KeyEvent(0, 0, KeyEvent.ACTION_UP, code, 0))
        idle()
    }

    private fun onNineKeysAfterHardwareTyping(type: Int = 1): Pair<ServiceHarness, TextEditorModel> {
        settingsPreferences().edit().putInt(SettingKeys.AndroidKeyboardType.STORAGE, type).commit()
        val field = Editors.direct()
        val harness = ServiceHarness(editor = field)
        harness.window.requestShow()
        harness.hardware(KeyEvent.KEYCODE_N)
        harness.hardware(KeyEvent.KEYCODE_DEL)
        assertEquals("", field.text)
        return harness to field
    }

    private fun ServiceHarness.switchTo(name: String) {
        openMenuPanel()
        named(menuPanel, "切换键盘").performClick()
        idle()
        named(menuPanel, name).performClick()
        idle()
    }

    private fun ServiceHarness.pinyin(): String {
        type("nihao")
        press(KeyAction.Space)
        return "你好"
    }

    @Test
    fun theFullKeyboardChosenAfterHardwareTypingOnNineKeysTypes() {
        val (harness, field) = onNineKeysAfterHardwareTyping()
        harness.switchTo("26键")
        assertEquals(harness.pinyin(), field.text)
    }

    @Test
    fun theFullKeyboardChosenAfterHardwareTypingOnFourteenKeysTypes() {
        val (harness, field) = onNineKeysAfterHardwareTyping(type = 2)
        harness.switchTo("26键")
        assertEquals(harness.pinyin(), field.text)
    }

    @Test
    fun aLayoutChangedInTheSettingsAfterHardwareTypingTypes() {
        val (harness, field) = onNineKeysAfterHardwareTyping()
        settingsPreferences().edit().putInt(SettingKeys.AndroidKeyboardType.STORAGE, 0).commit()
        harness.enterField(InputType.TYPE_CLASS_TEXT)
        assertEquals(harness.pinyin(), field.text)
    }

    @Test
    fun comingBackFromResizingAfterHardwareTypingKeepsNineKeys() {
        val (harness, field) = onNineKeysAfterHardwareTyping()
        harness.putOnScreen()
        harness.openMenuPanel()
        harness.named(harness.menuPanel, "调整键盘").performClick()
        idle()
        val done = harness.service.getString(R.string.toolbar_done)
        harness.rootView.findViewById<View>(R.id.keyboard_adjust).all()
            .first { (it as? android.widget.TextView)?.text?.toString() == done }.performClick()
        idle()
        harness.press(KeyAction.Digit('6'))
        harness.press(KeyAction.Digit('4'))
        harness.press(KeyAction.Space)
        assertEquals("你", field.text)
    }

    private class Spot(val x: Float, val y: Float)

    private fun ServiceHarness.within(view: View, x: Float, y: Float): Spot {
        var left = x
        var top = y
        var current = view
        while (current !== rootView) {
            left += current.left
            top += current.top
            current = current.parent as View
        }
        return Spot(left, top)
    }

    private fun ServiceHarness.key(label: String): Spot =
        cell { it.label == label }.let { within(keyboardView, it.centerX(), it.centerY()) }

    private fun ServiceHarness.cell(action: KeyAction): RectF = cell { it.action == action }

    private fun ServiceHarness.cell(wanted: (KeyboardLayouts.Key) -> Boolean): RectF {
        fun read(name: String) =
            KeyboardView::class.java.getDeclaredField(name).also { it.isAccessible = true }.get(keyboardView)
        val rows = (read("rows") as List<*>).map { it as List<*> }
        val row = rows.indexOfFirst { r -> r.any { wanted(it as KeyboardLayouts.Key) } }
        val column = rows[row].indexOfFirst { wanted(it as KeyboardLayouts.Key) }
        return ((read("keyRects") as List<*>)[row] as List<*>)[column] as RectF
    }

    private fun ServiceHarness.key(action: KeyAction): Spot =
        cell(action).let { within(keyboardView, it.centerX(), it.centerY()) }

    private fun ServiceHarness.send(action: Int, spot: Spot, size: Float = TIP, dx: Float = 0f, dy: Float = 0f) =
        send(action, listOf(0 to Spot(spot.x + dx, spot.y + dy)), size)

    private fun ServiceHarness.send(action: Int, fingers: List<Pair<Int, Spot>>, size: Float = TIP) {
        val properties = Array(fingers.size) { i -> MotionEvent.PointerProperties().also { it.id = fingers[i].first } }
        val coordinates = Array(fingers.size) { i ->
            MotionEvent.PointerCoords().also {
                it.x = fingers[i].second.x
                it.y = fingers[i].second.y
                it.touchMajor = size
                it.touchMinor = size * 0.8f
            }
        }
        val now = SystemClock.uptimeMillis()
        val event = MotionEvent.obtain(
            now, now, action, fingers.size, properties, coordinates, 0, 0, 1f, 1f, 0, 0, 0, 0
        )
        rootView.dispatchTouchEvent(event)
        event.recycle()
    }

    private fun shown(text: String = ""): Pair<ServiceHarness, TextEditorModel> {
        val field = Editors.direct(text)
        val harness = ServiceHarness(editor = field)
        harness.putOnScreen()
        return harness to field
    }

    private fun ServiceHarness.newInput() {
        val info = EditorInfo().also { it.inputType = InputType.TYPE_CLASS_TEXT }
        service.onStartInput(info, false)
        service.onStartInputView(info, false)
        idle()
    }

    private fun ServiceHarness.fieldChanges(type: Int = InputType.TYPE_CLASS_TEXT) {
        val info = EditorInfo().also { it.inputType = type }
        service.onFinishInputView(true)
        service.onFinishInput()
        service.onStartInput(info, false)
        service.onStartInputView(info, false)
        idle()
    }

    private fun ServiceHarness.restarts(type: Int) {
        val info = EditorInfo().also { it.inputType = type }
        service.onStartInput(info, true)
        service.onStartInputView(info, true)
        idle()
    }

    private fun heldAcross(change: (ServiceHarness) -> Unit): ServiceHarness {
        val (harness, _) = shown()
        val spot = harness.key(KeyAction.Letter('n'))
        harness.send(MotionEvent.ACTION_DOWN, spot)
        change(harness)
        harness.send(MotionEvent.ACTION_UP, spot)
        later(1000)
        return harness
    }

    @Test
    fun aLetterHeldAcrossANewFieldIsTypedThere() = assertEquals("n", heldAcross { it.fieldChanges() }.engine.raw())

    @Test
    fun aLetterHeldAcrossARestartIsTyped() =
        assertEquals("n", heldAcross { it.restarts(InputType.TYPE_CLASS_TEXT) }.engine.raw())

    @Test
    fun aLetterHeldWhileTheKeyboardIsPutAwayTypesNothing() {
        val harness = heldAcross {
            it.service.onFinishInputView(false)
            idle()
        }
        assertEquals("", harness.engine.raw())
    }

    @Test
    fun aLetterHeldWhileTheWindowGoesAfterTheInputEndsTypesNothing() {
        val harness = heldAcross {
            it.service.onFinishInputView(true)
            it.service.onWindowHidden()
            idle()
        }
        assertEquals("", harness.engine.raw())
    }

    private fun overlapping(harness: ServiceHarness, spots: List<Spot>, between: () -> Unit) {
        harness.send(MotionEvent.ACTION_DOWN, spots.first())
        for (index in 1 until spots.size) {
            val pair = listOf((index - 1) % 2 to spots[index - 1], index % 2 to spots[index])
                .sortedBy { it.first }
            val newcomer = pair.indexOfFirst { it.first == index % 2 }
            val shift = MotionEvent.ACTION_POINTER_INDEX_SHIFT
            later(80)
            harness.send(MotionEvent.ACTION_POINTER_DOWN or (newcomer shl shift), pair)
            between()
            later(80)
            harness.send(MotionEvent.ACTION_POINTER_UP or ((1 - newcomer) shl shift), pair)
        }
        later(80)
        harness.send(MotionEvent.ACTION_UP, listOf((spots.size - 1) % 2 to spots.last()))
        later(1000)
    }

    @Test
    fun sixDigitsSurviveTheFieldMovingOnUnderOverlappingPresses() {
        val (harness, _) = shown()
        harness.fieldChanges(InputType.TYPE_CLASS_NUMBER)
        val spots = "123456".map { harness.key(it.toString()) }
        harness.edits.clear()
        overlapping(harness, spots) { harness.fieldChanges(InputType.TYPE_CLASS_NUMBER) }
        assertEquals("123456", harness.committed.joinToString(""))
    }

    @Test
    fun tenLettersSurviveARestartAfterEachOne() {
        val secret = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        val (harness, _) = shown()
        harness.fieldChanges(secret)
        val spots = "qwertyuiop".map { harness.key(KeyAction.Letter(it)) }
        harness.edits.clear()
        overlapping(harness, spots) { harness.restarts(secret) }
        assertEquals("qwertyuiop", harness.committed.joinToString(""))
    }

    @Test
    fun enterHeldAcrossANewFieldDoesNothing() {
        val (harness, _) = shown()
        val spot = harness.key(KeyAction.Enter)
        harness.send(MotionEvent.ACTION_DOWN, spot)
        harness.fieldChanges()
        harness.edits.clear()
        harness.send(MotionEvent.ACTION_UP, spot)
        later(1000)
        assertTrue(harness.edits.joinToString(), harness.edits.isEmpty())
    }

    @Test
    fun theLongPressChoicesAreDroppedWithTheOldField() {
        val (harness, _) = shown()
        val spot = harness.key(KeyAction.Letter('e'))
        harness.send(MotionEvent.ACTION_DOWN, spot)
        later(600)
        assertTrue(harness.keyPopup.isAltShowing)
        harness.fieldChanges()
        harness.edits.clear()
        harness.send(MotionEvent.ACTION_UP, spot)
        later(1000)
        assertTrue(harness.edits.joinToString(), harness.edits.isEmpty())
        assertEquals("", harness.engine.raw())
    }

    @Test
    fun deletingByHoldingStopsAtTheNewField() {
        val (harness, field) = shown("abcdefghij")
        harness.selectText(8, 10)
        val spot = harness.key(KeyAction.Delete)
        harness.send(MotionEvent.ACTION_DOWN, spot)
        later(600)
        assertTrue(field.text.length < 8)
        field.replace("另一个框")
        harness.newInput()
        later(1000)
        harness.send(MotionEvent.ACTION_UP, spot)
        later(1000)
        assertEquals("另一个框", field.text)
    }

    private fun sliderHeld(direct: Boolean) {
        val (harness, field) = shown("abcdef")
        val spot = harness.key(KeyAction.Delete)
        val cell = harness.cell(KeyAction.Delete)
        fun finger(action: Int, dx: Float = 0f) {
            if (direct) {
                harness.keyboardView.onTouchEvent(
                    MotionEvent.obtain(0, 0, action, cell.centerX() + dx, cell.centerY(), 0)
                )
            } else {
                harness.send(action, spot, dx = dx)
            }
        }
        finger(MotionEvent.ACTION_DOWN)
        finger(MotionEvent.ACTION_MOVE, -40f)
        finger(MotionEvent.ACTION_MOVE, -120f)
        assertTrue(field.text.length < 6)
        field.replace("另一个框")
        harness.newInput()
        finger(MotionEvent.ACTION_UP, -120f)
        later(3000)
        assertEquals("另一个框", field.text)
    }

    @Test
    fun theSliderHeldAcrossANewInputDeletesNothing() = sliderHeld(direct = false)

    @Test
    fun theKeysDropTheirOwnPressToo() = sliderHeld(direct = true)

    private fun undoWindowHeld(direct: Boolean) {
        val (harness, field) = shown("abcdef")
        val spot = harness.key(KeyAction.Delete)
        val cell = harness.cell(KeyAction.Delete)
        fun finger(action: Int, dy: Float = 0f) {
            if (direct) {
                harness.keyboardView.onTouchEvent(
                    MotionEvent.obtain(0, 0, action, cell.centerX(), cell.centerY() + dy, 0)
                )
            } else {
                harness.send(action, spot, dy = dy)
            }
        }
        finger(MotionEvent.ACTION_DOWN)
        finger(MotionEvent.ACTION_MOVE, -60f)
        finger(MotionEvent.ACTION_UP, -60f)
        idle()
        assertEquals("", field.text)
        finger(MotionEvent.ACTION_DOWN)
        later(450)
        assertTrue(harness.keyPopup.isClearShowing)
        field.replace("另一个框")
        harness.newInput()
        finger(MotionEvent.ACTION_UP)
        later(3000)
        assertEquals("另一个框", field.text)
    }

    @Test
    fun theUndoWindowHeldAcrossANewInputDeletesNothing() = undoWindowHeld(direct = false)

    @Test
    fun theKeysDropTheirOwnUndoWindowToo() = undoWindowHeld(direct = true)

    private fun restingAtTheEdge(leave: (ServiceHarness) -> Unit): ServiceHarness {
        val (harness, _) = shown()
        repeat(10) {
            val spot = harness.key(KeyAction.Letter('n'))
            harness.send(MotionEvent.ACTION_DOWN, spot)
            later(20)
            harness.send(MotionEvent.ACTION_UP, spot)
            later(20)
        }
        harness.press(KeyAction.Space)
        idle()
        val last = harness.key(KeyAction.Letter('g'))
        harness.send(MotionEvent.ACTION_DOWN, last)
        harness.send(MotionEvent.ACTION_UP, last)
        harness.press(KeyAction.Space)
        later(10)
        val edge = harness.within(harness.keyboardView, 8f, harness.cell(KeyAction.Letter('a')).centerY())
        harness.send(MotionEvent.ACTION_DOWN, edge, size = PAD)
        assertEquals("", harness.engine.raw())
        leave(harness)
        harness.send(MotionEvent.ACTION_UP, edge, size = PAD)
        later(1000)
        return harness
    }

    @Test
    fun aTouchStillBeingJudgedIsTypedInTheNewField() =
        assertEquals("a", restingAtTheEdge { it.fieldChanges() }.engine.raw())

    @Test
    fun aTouchStillBeingJudgedIsDroppedWhenTheKeyboardIsPutAway() {
        val harness = restingAtTheEdge {
            it.service.onFinishInputView(false)
            idle()
        }
        assertEquals("", harness.engine.raw())
    }

    @Test
    fun aToolbarButtonHeldAcrossANewInputDoesNothing() {
        settingsPreferences().edit().putString(SettingKeys.AndroidToolbarItems.STORAGE, "trad").commit()
        val (harness, _) = shown()
        val bar = harness.rootView.findViewById<ToolbarView>(R.id.toolbar)
        val button = harness.named(bar, "简繁")
        val spot = harness.within(button, button.width / 2f, button.height / 2f)
        harness.send(MotionEvent.ACTION_DOWN, spot)
        later(20)
        harness.newInput()
        harness.send(MotionEvent.ACTION_UP, spot)
        later(1000)
        assertTrue(!settingsPreferences().getBoolean(SettingKeys.InputCharacterSet.STORAGE, false))
    }
}
