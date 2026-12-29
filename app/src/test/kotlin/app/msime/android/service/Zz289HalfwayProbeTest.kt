/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.app.Activity
import android.content.res.Configuration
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
import app.msime.android.data.RecentItems
import app.msime.android.editor.Editors
import app.msime.android.editor.TextEditorModel
import app.msime.android.keyboard.KeyAction
import app.msime.android.keyboard.KeyboardLayouts
import app.msime.android.keyboard.KeyboardView
import app.msime.android.panels.ToolbarView
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h800dp-mdpi")
class Zz289HalfwayProbeTest {
    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun View.all(): List<View> = listOf(this) +
        (this as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { g.getChildAt(it).all() } }.orEmpty()

    private fun ServiceHarness.tile(name: String): View =
        menuPanel.all().first { it.contentDescription?.toString()?.substringBefore('，') == name }

    private fun ServiceHarness.putOnScreen() {
        Robolectric.buildActivity(Activity::class.java).setup().visible().get().setContentView(rootView)
        idle()
    }

    private fun ServiceHarness.turn() {
        val turned = Configuration(service.resources.configuration).also {
            it.orientation = Configuration.ORIENTATION_LANDSCAPE
            it.screenWidthDp = 800
            it.screenHeightDp = 411
        }
        service.onConfigurationChanged(turned)
        idle()
    }

    private fun ServiceHarness.hardware(code: Int) {
        service.onKeyDown(code, KeyEvent(0, 0, KeyEvent.ACTION_DOWN, code, 0))
        service.onKeyUp(code, KeyEvent(0, 0, KeyEvent.ACTION_UP, code, 0))
        idle()
    }

    private fun typedAfterSwitching(hardwareFirst: Boolean): String {
        settingsPreferences().edit().putInt("keyboard_type", 1).commit()
        val field = Editors.direct()
        val harness = ServiceHarness(editor = field)
        if (hardwareFirst) {
            harness.window.requestShow()
            harness.hardware(KeyEvent.KEYCODE_N)
            harness.hardware(KeyEvent.KEYCODE_DEL)
        }
        assertEquals("", field.text)
        harness.openMenuPanel()
        harness.tile("切换键盘").performClick()
        idle()
        harness.tile("26键").performClick()
        idle()
        harness.type("nihao")
        harness.press(KeyAction.Space)
        return field.text
    }

    @Test
    fun control_switchingFromNineKeyThenTyping() = assertEquals("你好", typedAfterSwitching(false))

    @Test
    fun aHardwareLetterThenSwitchingFromNineKeyThenTyping() = assertEquals("你好", typedAfterSwitching(true))

    @Test
    fun turningWhileAdjusting() {
        val field = Editors.direct()
        val harness = ServiceHarness(editor = field)
        harness.putOnScreen()
        harness.openMenuPanel()
        harness.tile("调整键盘").performClick()
        idle()
        val overlay = harness.rootView.findViewById<View>(R.id.keyboard_adjust)
        assertEquals(View.VISIBLE, overlay.visibility)
        val now = SystemClock.uptimeMillis()
        fun send(action: Int, y: Float) = overlay.dispatchTouchEvent(MotionEvent.obtain(now, now, action, 50f, y, 0))
        send(MotionEvent.ACTION_DOWN, 10f)
        send(MotionEvent.ACTION_MOVE, -30f)
        harness.turn()
        send(MotionEvent.ACTION_MOVE, -60f)
        send(MotionEvent.ACTION_UP, -60f)
        idle()
        assertEquals(View.GONE, harness.rootView.findViewById<View>(R.id.keyboard_adjust).visibility)
        assertEquals(0, settingsPreferences().getInt("keyboard_height_percent", 0))
        harness.type("nihao")
        harness.press(KeyAction.Space)
        assertEquals("你好", field.text)
    }

    @Test
    fun turningOnEverySymbolSurface() {
        val surfaces = listOf<(ServiceHarness) -> Unit>(
            { it.press(KeyAction.NumberGrid) },
            {
                it.press(KeyAction.NumberPage)
                it.press(KeyAction.SymbolLock)
            },
            {
                it.press(KeyAction.Symbols)
                it.unified.onToggleLock()
            }
        )
        for (open in surfaces) {
            val field = Editors.direct()
            val harness = ServiceHarness(editor = field)
            harness.putOnScreen()
            open(harness)
            harness.turn()
            harness.press(KeyAction.Literal("（"))
            harness.press(KeyAction.Delete)
            assertEquals("|", field.marked)
            harness.press(KeyAction.ModeLetters)
            harness.type("nihao")
            harness.press(KeyAction.Space)
            assertEquals("你好|", field.marked)
            harness.retire()
        }
    }

    private class Finger(val view: KeyboardView) {
        private fun read(name: String) =
            KeyboardView::class.java.getDeclaredField(name).also { it.isAccessible = true }.get(view)

        private val cell: RectF
            get() {
                val rows = (read("rows") as List<*>).map { it as List<*> }
                val row = rows.indexOfFirst { r -> r.any { (it as KeyboardLayouts.Key).action == KeyAction.Delete } }
                val column = rows[row].indexOfFirst { (it as KeyboardLayouts.Key).action == KeyAction.Delete }
                return ((read("keyRects") as List<*>)[row] as List<*>)[column] as RectF
            }

        fun send(action: Int, dy: Float = 0f) =
            view.onTouchEvent(MotionEvent.obtain(0, 0, action, cell.centerX(), cell.centerY() + dy, 0))
    }

    private fun held(next: (ServiceHarness, TextEditorModel) -> Unit): TextEditorModel {
        val field = Editors.direct("abcdef")
        val harness = ServiceHarness(editor = field)
        harness.putOnScreen()
        val finger = Finger(harness.keyboardView)
        finger.send(MotionEvent.ACTION_DOWN)
        finger.send(MotionEvent.ACTION_MOVE, -60f)
        finger.send(MotionEvent.ACTION_UP, -60f)
        idle()
        assertEquals("", field.text)
        finger.send(MotionEvent.ACTION_DOWN)
        shadowOf(Looper.getMainLooper()).idleFor(450, TimeUnit.MILLISECONDS)
        assertTrue(harness.keyPopup.isClearShowing)
        next(harness, field)
        finger.send(MotionEvent.ACTION_UP)
        shadowOf(Looper.getMainLooper()).idleFor(3, TimeUnit.SECONDS)
        return field
    }

    @Test
    fun anotherFieldArrivesWhileTheUndoWindowIsHeld() {
        val field = held { harness, field ->
            field.replace("另一个框")
            val info = EditorInfo().also { it.inputType = InputType.TYPE_CLASS_TEXT }
            harness.service.onStartInput(info, false)
            harness.service.onStartInputView(info, false)
            idle()
        }
        assertEquals("另一个框", field.text)
    }

    @Test
    fun theScreenTurnsWhileTheUndoWindowIsHeld() {
        val field = held { harness, field ->
            field.replace("还在")
            harness.turn()
        }
        assertEquals("还在", field.text)
    }

    @Test
    fun secretFieldsLeaveNoTraceInTheSymbolList() {
        val harness = ServiceHarness(editor = Editors.direct())
        harness.enterField(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        harness.press(KeyAction.Symbols)
        harness.unified.onItemTap(0, "※")
        harness.enterField(InputType.TYPE_CLASS_TEXT, EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)
        harness.press(KeyAction.Symbols)
        harness.unified.onItemTap(0, "§")
        assertEquals(emptyList<String>(), RecentItems(application).symbols())
        assertEquals(emptyList<String>(), RecentItems(application).list())
    }

    @Test
    fun aStoredToolbarStaysAsItWas() {
        settingsPreferences().edit().putString("android.toolbar_items", "hide,ai,settings,width").commit()
        val harness = ServiceHarness(editor = Editors.direct())
        val bar = harness.rootView.findViewById<ToolbarView>(R.id.toolbar)
        assertEquals(listOf("hide", "ai", "settings", "width"), bar.tools.map { it.id })
    }
}
