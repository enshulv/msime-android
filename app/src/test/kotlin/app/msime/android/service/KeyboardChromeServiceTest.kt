/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import app.msime.android.R
import app.msime.android.core.MsimeInputService
import app.msime.android.home.ToolbarSettingsActivity
import app.msime.android.keyboard.KeyAction
import app.msime.android.keyboard.KeyboardLayouts
import app.msime.android.keyboard.KeyboardView
import app.msime.android.panels.ToolbarView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h800dp-mdpi")
class KeyboardChromeServiceTest {
    private fun ServiceHarness.root(): View = MsimeInputService::class.java.getDeclaredField("rootView")
        .also { it.isAccessible = true }
        .get(service) as View

    private fun ServiceHarness.layOut() = root().run {
        measure(
            View.MeasureSpec.makeMeasureSpec(411, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.AT_MOST)
        )
        layout(0, 0, measuredWidth, measuredHeight)
    }

    private fun View.all(): List<View> {
        val group = this as? ViewGroup ?: return listOf(this)
        return listOf(this) + (0 until group.childCount).flatMap { group.getChildAt(it).all() }
    }

    private fun ServiceHarness.texts(): List<String> =
        root().all().filterIsInstance<TextView>().map { it.text.toString() }

    private fun ServiceHarness.tap(text: String) =
        root().all().filterIsInstance<TextView>().first { it.text.toString() == text }.performClick()

    private fun ServiceHarness.longPressSettingsButton() = root().findViewById<ToolbarView>(R.id.toolbar)
        .all().first { it.contentDescription == "设置" }.performLongClick()

    private fun ServiceHarness.editor(): View = root().findViewById(R.id.toolbar_editor)

    @Test
    fun withoutSoftKeysTheToolbarIsEditedInTheSettingsApp() {
        RuntimeEnvironment.setQualifiers("+keysexposed-qwerty")
        val harness = ServiceHarness()
        harness.service.onEvaluateInputViewShown()
        harness.longPressSettingsButton()
        val started = shadowOf(harness.service).nextStartedActivity
        assertEquals(ToolbarSettingsActivity::class.java.name, started.component?.className)
        assertEquals(View.GONE, harness.editor().visibility)
    }

    @Test
    fun movingToAnotherFieldClosesTheToolbarEditor() {
        val harness = ServiceHarness()
        harness.longPressSettingsButton()
        assertEquals(View.VISIBLE, harness.editor().visibility)
        harness.service.onStartInputView(harness.service.currentInputEditorInfo, false)
        assertEquals(View.GONE, harness.editor().visibility)
    }

    private fun KeyboardView.touch(action: Int, x: Float, y: Float) {
        val event = MotionEvent.obtain(0, 0, action, x, y, 0)
        dispatchTouchEvent(event)
        event.recycle()
    }

    private fun KeyboardView.positionOf(wanted: KeyAction): Pair<Float, Float> {
        val pressed = mutableListOf<KeyAction>()
        setListener(object : KeyboardView.Listener {
            override fun onKey(key: KeyboardLayouts.Key, action: Int) {
                pressed.add(key.action)
            }

            override fun onHeightChanged() = Unit
        })
        for (y in 0 until height step 10) {
            for (x in 0 until width step 10) {
                pressed.clear()
                touch(MotionEvent.ACTION_DOWN, x.toFloat(), y.toFloat())
                touch(MotionEvent.ACTION_UP, x.toFloat(), y.toFloat())
                if (pressed == listOf(wanted)) return x.toFloat() to y.toFloat()
            }
        }
        throw AssertionError("no key for $wanted")
    }

    @Test
    fun aStoredSwipeSymbolIsTypedFromThePinyinKeyboard() {
        settingsPreferences().edit().putString("android.pinyin_swipe_symbols", "{\"q\":\"√\"}").commit()
        val harness = ServiceHarness()
        harness.layOut()
        val keyboard: KeyboardView = harness.root().findViewById(R.id.keyboard_view)
        val (x, y) = keyboard.positionOf(KeyAction.Letter('q'))
        keyboard.setListener(harness.service)
        keyboard.touch(MotionEvent.ACTION_DOWN, x, y)
        keyboard.touch(MotionEvent.ACTION_MOVE, x, y + 60)
        keyboard.touch(MotionEvent.ACTION_UP, x, y + 60)
        assertEquals(listOf("√"), harness.committed)
    }

    @Test
    fun theFirstCharacterComesFromThePressedCandidate() {
        val harness = ServiceHarness()
        harness.type("shiji")
        val pressed = harness.engine.candidates().withIndex().first { (index, candidate) ->
            index > 0 && candidate.text.length >= 2 && candidate.text[0] != harness.engine.candidates()[0].text[0]
        }
        harness.layOut()
        harness.service.onCandidateLongPress(pressed.index, pressed.value.text, 10f, 10f)
        harness.tap("上屏首字")
        assertEquals(listOf(pressed.value.text.take(1)), harness.committed)
    }

    @Test
    fun typingOnAHardwareKeyboardClosesTheCandidateMenu() {
        val harness = ServiceHarness()
        harness.type("nihao")
        harness.layOut()
        harness.service.onCandidateLongPress(0, "你好", 10f, 10f)
        assertTrue("上屏末字" in harness.texts())
        harness.service.onKeyDown(KeyEvent.KEYCODE_A, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_A))
        assertTrue("上屏末字" !in harness.texts())
    }

    @Test
    fun backAndVolumeOnAStripThatOnlyShowedANoticeAreHarmless() {
        val harness = ServiceHarness()
        harness.layOut()
        val strip = harness.candidateStrip
        strip.setCandidates("notice", emptyList())
        strip.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(137, View.MeasureSpec.EXACTLY)
        )
        strip.layout(0, 0, 1080, 137)
        for (key in listOf(KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN)) {
            harness.service.onKeyDown(key, KeyEvent(KeyEvent.ACTION_DOWN, key))
            harness.service.onKeyUp(key, KeyEvent(KeyEvent.ACTION_UP, key))
        }
        assertEquals(emptyList<String>(), harness.committed)
    }
}
