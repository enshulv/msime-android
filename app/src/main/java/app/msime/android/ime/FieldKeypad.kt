/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.text.InputType
import android.view.inputmethod.EditorInfo
import app.msime.android.keyboard.KeyboardLayout

class FieldKeypad : KeyboardFeature {
    private var fieldClass = InputType.TYPE_NULL
    private var dismissed = false

    override fun inputStarted(info: EditorInfo?, restarting: Boolean) {
        val next = (info?.inputType ?: InputType.TYPE_NULL) and InputType.TYPE_MASK_CLASS
        if (!restarting || next != fieldClass) dismissed = false
        fieldClass = next
    }

    fun layout(): KeyboardLayout? = if (dismissed) {
        null
    } else {
        when (fieldClass) {
            InputType.TYPE_CLASS_NUMBER -> KeyboardLayout.FIELD_NUMBER
            InputType.TYPE_CLASS_PHONE -> KeyboardLayout.FIELD_PHONE
            InputType.TYPE_CLASS_DATETIME -> KeyboardLayout.FIELD_DATETIME
            else -> null
        }
    }

    fun dismiss() {
        dismissed = true
    }
}
