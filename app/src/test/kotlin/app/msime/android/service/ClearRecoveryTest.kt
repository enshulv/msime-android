/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import android.os.Looper
import android.text.InputType
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.TextView
import app.msime.android.R
import app.msime.android.editor.EditorModel
import app.msime.android.editor.Editors
import app.msime.android.keyboard.KeyAction
import app.msime.android.keyboard.KeyboardLayouts
import app.msime.android.keyboard.KeyboardView
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

private const val HINT = "下滑删除键可找回"

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h800dp-mdpi")
class ClearRecoveryTest {
    private class Finger(val harness: ServiceHarness) {
        private val view: KeyboardView = harness.keyboardView.also {
            it.measure(
                View.MeasureSpec.makeMeasureSpec(411, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
            )
            it.layout(0, 0, it.measuredWidth, it.measuredHeight)
        }
        private val key = cell()

        private fun read(name: String) = KeyboardView::class.java.getDeclaredField(name)
            .also { it.isAccessible = true }
            .get(view)

        private fun cell(): RectF {
            val rows = (read("rows") as List<*>).map { it as List<*> }
            val row = rows.indexOfFirst { line ->
                line.any { (it as KeyboardLayouts.Key).action == KeyAction.Delete }
            }
            val column = rows[row].indexOfFirst { (it as KeyboardLayouts.Key).action == KeyAction.Delete }
            return ((read("keyRects") as List<*>)[row] as List<*>)[column] as RectF
        }

        private fun send(action: Int, dx: Float, dy: Float) {
            val event = MotionEvent.obtain(0, 0, action, key.centerX() + dx, key.centerY() + dy, 0)
            view.onTouchEvent(event)
            event.recycle()
        }

        fun swipe(dy: Float, dx: Float = 0f) {
            send(MotionEvent.ACTION_DOWN, 0f, 0f)
            send(MotionEvent.ACTION_MOVE, dx, dy)
            send(MotionEvent.ACTION_UP, dx, dy)
        }

        fun clear() = swipe(-60f)

        fun recover() = swipe(32f)
    }

    private fun later(millis: Long) = shadowOf(Looper.getMainLooper()).idleFor(millis, TimeUnit.MILLISECONDS)

    private fun cleared(field: EditorModel, left: String = ""): Finger {
        val finger = Finger(ServiceHarness(editor = field))
        finger.clear()
        assertEquals(left, field.text)
        return finger
    }

    private fun views(view: View): List<View> = listOf(view) + children(view).flatMap { views(it) }

    private fun children(view: View): List<View> {
        val group = view as? ViewGroup ?: return emptyList()
        return (0 until group.childCount).map { group.getChildAt(it) }
    }

    private fun hint(finger: Finger): TextView? {
        val root = generateSequence<View>(finger.harness.keyboardView) { it.parent as? View }.last()
        return views(root.findViewById(R.id.top_strip)).filterIsInstance<TextView>()
            .firstOrNull { it.text.toString() == HINT }
    }

    @Test
    fun swipingDownPutsTheTextAndCursorBack() {
        val field = Editors.direct("abcdef", at = 2)
        val finger = cleared(field, left = "cdef")

        finger.recover()

        assertEquals("abcdef", field.text)
        finger.harness.press(KeyAction.Direct('0'))
        assertEquals("ab0cdef", field.text)
    }

    @Test
    fun aLongTextComesBackWhole() {
        val text = "甲".repeat(9000) + "乙".repeat(9000)
        val field = Editors.direct(text, at = 9000)
        val finger = cleared(field, left = "乙".repeat(9000))

        finger.recover()

        assertEquals(text, field.text)
    }

    @Test
    fun aCursorMovedElsewhereNeitherGetsTheTextBackNorLosesACharacter() {
        val field = Editors.direct("abcdef", at = 2)
        val finger = cleared(field, left = "cdef")
        field.select(3, 3)

        finger.recover()
        finger.recover()
        assertEquals("cdef", field.text)

        field.select(0, 0)
        finger.recover()
        assertEquals("abcdef", field.text)
    }

    @Test
    fun aTextTooLongToKeepIsClearedWithoutAnOffer() {
        val field = Editors.direct("字".repeat(70_000))
        val finger = cleared(field)

        assertTrue(hint(finger) == null)
        finger.recover()

        assertEquals("", field.text)
    }

    @Test
    fun theSpellingComesBackToo() {
        val field = Editors.direct("正文")
        val harness = ServiceHarness(editor = field)
        harness.type("nihao")
        val finger = Finger(harness)
        finger.clear()
        assertFalse(harness.engine.composing())

        finger.recover()

        assertTrue(harness.engine.composing())
        assertEquals("nihao", harness.engine.raw())
    }

    @Test
    fun clearingTheTextAfterTheSpellingKeepsBoth() {
        val field = Editors.direct("正文")
        val harness = ServiceHarness(editor = field)
        harness.type("nihao")
        val finger = Finger(harness)
        finger.clear()
        finger.clear()
        assertEquals("", field.text)

        finger.recover()

        assertEquals("nihao", harness.engine.raw())
        assertTrue(field.text, field.text.startsWith("正文"))
    }

    @Test
    fun aPartlyPickedLineComesBackWithoutLosingThePickedWords() {
        val field = Editors.direct("正文")
        val harness = ServiceHarness(editor = field)
        harness.type("nihaoshijie")
        harness.input.select(harness.engine.candidates().indexOfFirst { it.text == "你好" })
        val finger = Finger(harness)
        finger.clear()

        finger.recover()

        assertTrue(field.text.startsWith("正文你好"))
        assertEquals("shijie", harness.engine.raw())
    }

    private fun keepsNothing(inputType: Int, options: Int = 0) {
        val field = Editors.direct("secret")
        val harness = ServiceHarness(editor = field)
        harness.enterField(inputType, options)
        val finger = Finger(harness)
        finger.clear()
        assertEquals("", field.text)
        assertTrue(hint(finger) == null)

        finger.recover()

        assertEquals("", field.text)
    }

    @Test
    fun aPasswordFieldKeepsNothing() = keepsNothing(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)

    @Test
    fun aFieldThatAsksForPrivacyKeepsNothing() =
        keepsNothing(InputType.TYPE_CLASS_TEXT, EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)

    @Test
    fun anotherBoxOfTheSamePageGivesUpTheOldText() {
        val field = Editors.direct("abcdef")
        val finger = cleared(field)
        val next = EditorInfo().also {
            it.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT
        }

        finger.harness.service.onStartInput(next, true)
        finger.recover()

        assertEquals("", field.text)
    }

    @Test
    fun aTextTheFieldRefusesIsKeptForAnotherTry() {
        val field = Editors.direct("abcdef")
        val finger = cleared(field)
        finger.harness.refusesCommits = true
        finger.recover()
        assertEquals("", field.text)

        finger.harness.refusesCommits = false
        finger.recover()

        assertEquals("abcdef", field.text)
    }

    @Test
    fun aTextThatNeverArrivesIsKeptForAnotherTry() {
        val field = Editors.direct("abcdef")
        val finger = cleared(field)
        finger.harness.swallowsCommits = true
        finger.recover()

        finger.harness.swallowsCommits = false
        finger.recover()

        assertEquals("abcdef", field.text)
    }

    @Test
    fun typingGivesUpTheOldText() {
        val field = Editors.direct("abcdef")
        val finger = cleared(field)
        finger.harness.press(KeyAction.Direct('1'))
        finger.harness.press(KeyAction.Delete)

        finger.recover()

        assertEquals("", field.text)
    }

    @Test
    fun anotherFieldGivesUpTheOldText() {
        val field = Editors.direct("abcdef")
        val finger = cleared(field)

        finger.harness.enterField(InputType.TYPE_CLASS_TEXT)
        finger.recover()

        assertEquals("", field.text)
    }

    @Test
    fun hidingTheKeyboardGivesUpTheOldText() {
        val field = Editors.direct("abcdef")
        val finger = cleared(field)

        finger.harness.service.onFinishInputView(false)
        finger.recover()

        assertEquals("", field.text)
    }

    @Test
    fun theOldTextIsKeptForAMinute() {
        val kept = Editors.direct("abcdef")
        val first = cleared(kept)
        later(59_000)
        first.recover()
        assertEquals("abcdef", kept.text)

        val dropped = Editors.direct("abcdef")
        val second = cleared(dropped)
        later(61_000)
        second.recover()
        assertEquals("", dropped.text)
    }

    @Test
    fun aShortOrSlantedSwipeDownRecoversNothing() {
        val field = Editors.direct("abcdef")
        val finger = cleared(field)

        finger.swipe(32f, dx = 20f)

        assertEquals("", field.text)
    }

    @Test
    fun withNothingToRecoverASwipeDownIsATap() {
        val field = Editors.direct("abcdef")
        val finger = Finger(ServiceHarness(editor = field))

        finger.recover()

        assertEquals("abcde", field.text)
    }

    @Test
    fun theFirstTwoClearsSaySoAndTappingThatRecovers() {
        val field = Editors.direct("abcdef")
        val finger = cleared(field)
        val first = hint(finger)!!

        first.performClick()

        assertEquals("abcdef", field.text)
        assertTrue(hint(finger) == null)
        finger.clear()
        assertTrue(hint(finger) != null)
        later(5_100)
        assertTrue(hint(finger) == null)
        finger.recover()
        assertEquals("abcdef", field.text)
        finger.clear()
        assertTrue(hint(finger) == null)
    }

    @Test
    fun typingTakesTheLineAway() {
        val finger = cleared(Editors.direct("abcdef"))

        finger.harness.press(KeyAction.Letter('n'))

        assertTrue(hint(finger) == null)
    }
}
