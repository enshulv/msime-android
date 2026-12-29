/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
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

    private fun ServiceHarness.cell(action: KeyAction): RectF {
        fun read(name: String) =
            KeyboardView::class.java.getDeclaredField(name).also { it.isAccessible = true }.get(keyboardView)
        val rows = (read("rows") as List<*>).map { it as List<*> }
        val row = rows.indexOfFirst { r -> r.any { (it as KeyboardLayouts.Key).action == action } }
        val column = rows[row].indexOfFirst { (it as KeyboardLayouts.Key).action == action }
        return ((read("keyRects") as List<*>)[row] as List<*>)[column] as RectF
    }

    private fun ServiceHarness.key(action: KeyAction): Spot =
        cell(action).let { within(keyboardView, it.centerX(), it.centerY()) }

    private fun ServiceHarness.send(action: Int, spot: Spot, size: Float = TIP, dy: Float = 0f) {
        val properties = arrayOf(MotionEvent.PointerProperties().also { it.id = 0 })
        val coordinates = arrayOf(
            MotionEvent.PointerCoords().also {
                it.x = spot.x
                it.y = spot.y + dy
                it.touchMajor = size
                it.touchMinor = size * 0.8f
            }
        )
        val now = SystemClock.uptimeMillis()
        val event = MotionEvent.obtain(now, now, action, 1, properties, coordinates, 0, 0, 1f, 1f, 0, 0, 0, 0)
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

    private fun heldWhile(action: KeyAction, leave: (ServiceHarness) -> Unit) {
        val (harness, field) = shown()
        val spot = harness.key(action)
        harness.send(MotionEvent.ACTION_DOWN, spot)
        leave(harness)
        harness.send(MotionEvent.ACTION_UP, spot)
        later(1000)
        assertTrue(harness.edits.joinToString(), harness.edits.isEmpty())
        assertTrue(!harness.engine.composing())
        assertEquals("", field.text)
        harness.send(MotionEvent.ACTION_DOWN, spot)
        harness.send(MotionEvent.ACTION_UP, spot)
        idle()
        assertTrue(harness.engine.composing())
    }

    @Test
    fun aLetterHeldAcrossANewInputTypesNothing() = heldWhile(KeyAction.Letter('n')) { it.newInput() }

    @Test
    fun aLetterHeldWhileTheFieldChangesTypesNothing() = heldWhile(KeyAction.Letter('n')) {
        val info = EditorInfo().also { info -> info.inputType = InputType.TYPE_CLASS_TEXT }
        it.service.onStartInput(info, false)
        idle()
    }

    @Test
    fun aLetterHeldWhileTheKeyboardIsPutAwayTypesNothing() = heldWhile(KeyAction.Letter('n')) {
        it.service.onFinishInputView(false)
        idle()
    }

    @Test
    fun deletingByHoldingStopsAtTheNewField() {
        val (harness, field) = shown("abcdefghij")
        val spot = harness.key(KeyAction.Delete)
        harness.send(MotionEvent.ACTION_DOWN, spot)
        later(600)
        assertTrue(field.text.length < 10)
        field.replace("另一个框")
        harness.newInput()
        later(1000)
        harness.send(MotionEvent.ACTION_UP, spot)
        later(1000)
        assertEquals("另一个框", field.text)
    }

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
    fun theKeysDropTheirOwnPressToo() = undoWindowHeld(direct = true)

    @Test
    fun aTouchStillBeingJudgedIsDroppedWithTheRest() {
        val (harness, field) = shown()
        repeat(10) {
            val spot = harness.key(KeyAction.Letter('n'))
            harness.send(MotionEvent.ACTION_DOWN, spot)
            later(20)
            harness.send(MotionEvent.ACTION_UP, spot)
            later(20)
        }
        harness.press(KeyAction.Space)
        idle()
        val before = field.text
        val last = harness.key(KeyAction.Letter('g'))
        harness.send(MotionEvent.ACTION_DOWN, last)
        harness.send(MotionEvent.ACTION_UP, last)
        harness.press(KeyAction.Space)
        later(10)
        val typed = field.text
        assertTrue(typed.length > before.length)
        val edge = harness.within(harness.keyboardView, 8f, harness.cell(KeyAction.Letter('a')).centerY())
        harness.edits.clear()
        harness.send(MotionEvent.ACTION_DOWN, edge, size = PAD)
        harness.newInput()
        harness.edits.clear()
        harness.send(MotionEvent.ACTION_UP, edge, size = PAD)
        later(1000)
        assertTrue(harness.edits.joinToString(), harness.edits.isEmpty())
        assertTrue(!harness.engine.composing())
    }

    @Test
    fun aToolbarButtonHeldAcrossANewInputDoesNothing() {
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
