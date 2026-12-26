/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.privacy

import android.text.InputType
import android.view.inputmethod.EditorInfo
import app.msime.android.clipboard.ClipboardHistory
import app.msime.android.data.ClipboardCapture
import app.msime.android.settings.SettingsStore
import app.msime.android.testing.FakeContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PrivacyGateTest {
    private val gate = PrivacyGate()
    private val password = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD

    @Test
    fun passwordFieldsAndNoLearningFieldsAreSensitive() {
        gate.onEditor(password, EditorInfo.IME_ACTION_DONE)
        assertNull(gate.permit())
        gate.onEditor(InputType.TYPE_CLASS_TEXT, EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)
        assertTrue(gate.sensitive)
        gate.onEditor(InputType.TYPE_CLASS_TEXT, EditorInfo.IME_ACTION_DONE)
        assertNotNull(gate.permit())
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
        val capture = ClipboardCapture(context, history, SettingsStore(context), gate::permit)
        gate.onEditor(password, 0)
        assertFalse(capture.offer("hunter2"))
        assertEquals(emptyList<String>(), history.entries())
    }
}
