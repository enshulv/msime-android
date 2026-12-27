/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.graphics.RectF
import android.os.Looper
import android.text.InputType
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import app.msime.android.core.AssetInstaller
import app.msime.android.keyboard.KeyAction
import app.msime.android.keyboard.KeyboardLayout
import app.msime.android.keyboard.KeyboardLayouts
import app.msime.android.keyboard.KeyboardView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-mdpi")
class FirstLoadKeysTest {
    private fun awaitTheLoader() =
        Thread.getAllStackTraces().keys.filter { it.name == "msime-init" }.forEach { it.join(30_000) }

    private fun preparedButNotYetShown(keys: ServiceHarness.() -> Unit): ServiceHarness {
        lateinit var harness: ServiceHarness
        synchronized(AssetInstaller) {
            harness = ServiceHarness(awaitLoad = false)
            harness.type("n")
        }
        awaitTheLoader()
        harness.keys()
        shadowOf(Looper.getMainLooper()).idle()
        return harness
    }

    @Test
    fun aLetterTappedBeforeThePreferencesAreInFollowsTheHeldOnes() {
        val harness = preparedButNotYetShown { type("i") }
        assertEquals("ni", harness.engine.raw())
    }

    private fun ServiceHarness.swipeDown(letter: Char) {
        val view = keyboardView
        view.measure(
            View.MeasureSpec.makeMeasureSpec(411, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
        fun field(name: String) = KeyboardView::class.java.getDeclaredField(name)
            .also { it.isAccessible = true }
            .get(view) as List<*>
        val rows = field("rows").map { it as List<*> }
        val wanted = KeyAction.Letter(letter)
        val row = rows.indexOfFirst { line -> line.any { (it as KeyboardLayouts.Key).action == wanted } }
        val column = rows[row].indexOfFirst { (it as KeyboardLayouts.Key).action == wanted }
        val cell = (field("keyRects")[row] as List<*>)[column] as RectF
        listOf(MotionEvent.ACTION_DOWN to 0f, MotionEvent.ACTION_MOVE to 40f, MotionEvent.ACTION_UP to 40f)
            .forEach { (action, moved) ->
                val event = MotionEvent.obtain(0, 0, action, cell.centerX(), cell.centerY() + moved, 0)
                view.onTouchEvent(event)
                event.recycle()
            }
    }

    @Test
    fun aMarkTappedDuringTheLoadKeepsItsPlaceBetweenTheLetters() {
        val harness = preparedButNotYetShown {
            press(KeyAction.Punctuation(','))
            type("i")
        }
        assertTrue(harness.screen, harness.screen.length == 3 && harness.screen.endsWith("，i"))
    }

    @Test
    fun aSymbolSwipedDuringTheLoadIsTypedAfterTheLetters() {
        val harness = preparedButNotYetShown { swipeDown('m') }
        assertTrue(harness.screen, harness.screen.length == 2 && harness.screen.endsWith("？"))
    }

    @Test
    fun aSymbolSwipedOnTheLockedEnglishKeyboardDuringTheLoadIsTyped() {
        settingsPreferences().edit().putString("input.punctuation_lock", "chinese").commit()
        val harness = preparedButNotYetShown {
            press(KeyAction.Language)
            swipeDown('m')
        }
        assertEquals("n？", harness.screen)
    }

    @Test
    fun aHardwareLetterBeforeThePreferencesAreInGoesToTheApplication() {
        val harness = preparedButNotYetShown {
            assertFalse(service.onKeyDown(KeyEvent.KEYCODE_I, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_I)))
        }
        assertEquals("n", harness.engine.raw())
    }

    @Test
    fun lettersTypedDuringTheLoadStayWhenTheKeyboardIsShownAgain() {
        lateinit var harness: ServiceHarness
        synchronized(AssetInstaller) {
            harness = ServiceHarness(awaitLoad = false)
            harness.type("ni")
            harness.service.onFinishInputView(false)
        }
        awaitTheLoader()
        shadowOf(Looper.getMainLooper()).idle()
        harness.service.onStartInputView(EditorInfo().also { it.inputType = InputType.TYPE_CLASS_TEXT }, false)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("ni", harness.screen)
        harness.type("a")
        assertEquals("nia", harness.screen)
    }

    @Test
    fun theLettersKeyOfTheNumberPadWorksDuringTheLoad() {
        synchronized(AssetInstaller) {
            val harness = ServiceHarness(InputType.TYPE_CLASS_NUMBER, awaitLoad = false)
            assertTrue(harness.keyboardView.shownLayout != KeyboardLayout.QWERTY)
            harness.press(KeyAction.ModeLetters)
            assertEquals(KeyboardLayout.QWERTY, harness.keyboardView.shownLayout)
        }
    }

    @Test
    fun aLetterSwipedTheOtherWayDuringTheLoadIsNotLost() {
        val harness = preparedButNotYetShown { press(KeyAction.Letter('i'), KeyboardLayouts.ACTION_SWIPE_UP) }
        assertEquals("ni", harness.engine.raw())
    }

    @Test
    fun aSymbolThatIsNotAMarkSwipedDuringTheLoadFollowsTheLetters() {
        val harness = preparedButNotYetShown { swipeDown('a') }
        assertTrue(harness.screen, harness.screen.length == 2 && harness.screen.endsWith("@"))
    }
}
