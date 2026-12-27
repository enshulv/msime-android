/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.content.res.Configuration
import android.os.Looper
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-mdpi")
class RotationServiceTest {
    private fun typedThenTurned(preeditStyle: String?): ServiceHarness {
        if (preeditStyle != null) {
            settingsPreferences().edit().putString("appearance.inline_preedit_style", preeditStyle).commit()
        }
        val keyboard = ServiceHarness()
        keyboard.type("ni")
        shadowOf(Looper.getMainLooper()).idle()
        val turned = Configuration(keyboard.service.resources.configuration).also {
            it.orientation = Configuration.ORIENTATION_LANDSCAPE
            it.screenWidthDp = 891
            it.screenHeightDp = 411
        }
        keyboard.service.onConfigurationChanged(turned)
        shadowOf(Looper.getMainLooper()).idle()
        return keyboard
    }

    @Test
    fun lettersNotShownInTheFieldAreNotLostWhenTheScreenTurns() {
        assertEquals("ni", typedThenTurned("empty").screen)
    }

    @Test
    fun lettersShownInTheFieldStayOnceWhenTheScreenTurns() {
        val keyboard = typedThenTurned(null)
        assertEquals("ni", keyboard.screen)
        assertEquals("", keyboard.engine.raw())
    }
}
