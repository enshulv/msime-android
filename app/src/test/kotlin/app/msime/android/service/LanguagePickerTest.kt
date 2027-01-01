/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.app.Dialog
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import app.msime.android.R
import app.msime.android.core.MsimeEngine
import app.msime.android.home.PickerRecorder
import app.msime.android.keyboard.KeyAction
import app.msime.android.keyboard.KeyboardLayouts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-mdpi")
class LanguagePickerTest {
    private val application = RuntimeEnvironment.getApplication()
    private val keyboard = ServiceHarness().also { it.attach() }

    private fun views(view: View): List<View> = listOf(view) +
        if (view is ViewGroup) (0 until view.childCount).flatMap { views(view.getChildAt(it)) } else emptyList()

    private fun open(): Dialog {
        keyboard.press(KeyAction.Language, KeyboardLayouts.ACTION_LONG_PRESS)
        return ShadowDialog.getLatestDialog().also { assertTrue(it.isShowing) }
    }

    private fun Dialog.words() =
        views(window!!.decorView).filterIsInstance<TextView>().map { it.text.toString() }.filter { it.isNotEmpty() }

    private fun Dialog.surroundings() =
        window!!.decorView.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as ViewGroup

    private fun Dialog.pick(name: Int) {
        val row = views(window!!.decorView).filterIsInstance<TextView>()
            .first { it.text.toString() == application.getString(name) }
        generateSequence<View>(row) { it.parent as? View }.first { it.hasOnClickListeners() }.performClick()
        assertFalse(isShowing)
    }

    @Test
    fun holdingTheLanguageKeyOpensACardInTheMiddle() {
        val dialog = open()

        assertEquals(listOf("切换输入法", "中文", "拼音", "日文", "日本語", "英文", "English", "其他输入法"), dialog.words())
        val card = dialog.surroundings().getChildAt(0)
        val spot = card.layoutParams as FrameLayout.LayoutParams
        assertEquals(Gravity.CENTER, spot.gravity)
        assertEquals(272, spot.width)
        val place = dialog.window!!.attributes
        assertEquals(WindowManager.LayoutParams.TYPE_APPLICATION_ATTACHED_DIALOG, place.type)
        assertTrue(place.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE != 0)
    }

    @Test
    fun pickingALanguageSwitchesToItAndLeavesTheSpelling() {
        keyboard.type("ni")
        open().pick(R.string.language_japanese)
        assertEquals(MsimeEngine.MODE_JAPANESE, keyboard.languageMode)
        assertFalse(keyboard.engine.composing())
        assertEquals("日", keyboard.keyboardView.languageBadge)

        open().pick(R.string.language_english)
        assertEquals(MsimeEngine.MODE_ENGLISH, keyboard.languageMode)

        open().pick(R.string.language_chinese)
        assertEquals(MsimeEngine.MODE_CHINESE, keyboard.languageMode)
    }

    @Test
    fun pickingTheLanguageInUseKeepsTheSpelling() {
        keyboard.type("ni")
        open().pick(R.string.language_chinese)

        assertEquals("ni", keyboard.engine.raw())
    }

    @Test
    fun movingToAnotherFieldPutsTheCardAway() {
        val dialog = open()
        keyboard.service.onStartInputView(keyboard.service.currentInputEditorInfo, false)

        assertFalse(dialog.isShowing)
    }

    @Test
    fun leavingTheCardKeepsTheLanguageAndTheSpelling() {
        keyboard.type("ni")
        val touched = open()
        touched.surroundings().performClick()
        assertFalse(touched.isShowing)

        val backed = open()
        assertTrue(keyboard.service.onKeyDown(KeyEvent.KEYCODE_BACK, null))
        assertFalse(backed.isShowing)

        assertEquals(MsimeEngine.MODE_CHINESE, keyboard.languageMode)
        assertEquals("ni", keyboard.engine.raw())
    }

    @Test
    @Config(shadows = [PickerRecorder::class])
    fun otherKeyboardsOpenTheSystemList() {
        val before = PickerRecorder.shown
        open().pick(R.string.language_other_keyboard)

        assertEquals(before + 1, PickerRecorder.shown)
    }

    @Test
    fun hidingTheKeyboardPutsTheCardAway() {
        val dialog = open()
        keyboard.service.onFinishInputView(false)

        assertFalse(dialog.isShowing)
        assertEquals(MsimeEngine.MODE_CHINESE, keyboard.languageMode)
    }
}
