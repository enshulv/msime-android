/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.inputmethodservice.InputMethodService
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowService

@Implements(InputMethodService::class)
class SwitchRecorder : ShadowService() {
    @Implementation
    fun switchInputMethod(id: String) {
        require(!missing) { "unknown id" }
        switched.add(id)
    }

    companion object {
        val switched = mutableListOf<String>()
        var missing = false
    }
}
