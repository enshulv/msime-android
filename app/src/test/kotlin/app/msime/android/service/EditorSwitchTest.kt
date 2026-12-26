/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.text.InputType
import android.view.inputmethod.EditorInfo
import app.msime.android.keyboard.KeyAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EditorSwitchTest {
    private fun ServiceHarness.moveTo(imeOptions: Int = 0) {
        val info = EditorInfo().also {
            it.inputType = InputType.TYPE_CLASS_TEXT
            it.imeOptions = imeOptions
        }
        service.onStartInput(info, false)
        service.onStartInputView(info, false)
    }

    @Test
    fun returningToTheEditorDoesNotRepeatTheUnfinishedPreedit() {
        val keyboard = ServiceHarness()
        keyboard.type("nihao")
        keyboard.editorLetsGoOfComposing()
        keyboard.moveTo()
        assertEquals("ni hao", keyboard.screen)
    }

    @Test
    fun nothingLearnedInANoLearningFieldSurvivesIt() {
        val keyboard = ServiceHarness()
        keyboard.moveTo(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)
        keyboard.type("shi")
        val second = keyboard.engine.candidates()[1].text
        keyboard.service.onCandidateSelected(1)
        keyboard.moveTo()
        keyboard.type("shi")
        assertNotEquals(second, keyboard.engine.candidates().first().text)
    }
}
