/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.text.InputType
import android.view.inputmethod.EditorInfo
import app.msime.android.clipboard.ClipboardHistory
import app.msime.android.data.ClipboardCapture
import app.msime.android.settings.SettingsStore
import app.msime.android.testing.FakeContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PrivacyGateTest {
    @Test
    fun learningStopsInASensitiveFieldWhateverTheSettingSays() {
        val gate = PrivacyGate()
        gate.onEditor(InputType.TYPE_CLASS_TEXT, EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)
        assertFalse(gate.allowsLearning(true))
        gate.onEditor(InputType.TYPE_CLASS_TEXT, 0)
        assertTrue(gate.allowsLearning(true))
        assertFalse(gate.allowsLearning(false))
    }

    private val gate = PrivacyGate()
    private val password = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD

    @Test
    fun passwordFieldsAndNoLearningFieldsAreSensitive() {
        gate.onEditor(password, EditorInfo.IME_ACTION_DONE)
        assertTrue(gate.sensitive)
        gate.onEditor(InputType.TYPE_CLASS_TEXT, EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)
        assertTrue(gate.sensitive)
        gate.onEditor(InputType.TYPE_CLASS_TEXT, EditorInfo.IME_ACTION_DONE)
        assertFalse(gate.sensitive)
    }

    @Test
    fun leavingTheFieldEndsTheSensitiveState() {
        gate.onEditor(password, 0)
        gate.onEditorFinished()
        assertFalse(gate.sensitive)
    }

    @Test
    fun nothingCopiedInASensitiveFieldReachesTheHistory() {
        val context = FakeContext()
        val history = ClipboardHistory(context)
        val capture = ClipboardCapture(context, history, SettingsStore(context)) { !gate.sensitive }
        gate.onEditor(password, 0)
        assertFalse(capture.offer("hunter2"))
        assertEquals(emptyList<String>(), history.entries())
    }
}
