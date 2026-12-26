/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.graphics.Insets
import android.view.View
import android.view.WindowInsets
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-420dpi")
class InsetsTest {
    private fun paddingFor(navigationBar: Int): Int {
        val root: View = ServiceHarness().service.onCreateInputView()
        val insets = WindowInsets.Builder()
            .setInsets(WindowInsets.Type.navigationBars(), Insets.of(0, 0, 0, navigationBar))
            .build()
        root.dispatchApplyWindowInsets(insets)
        return root.paddingBottom
    }

    @Test
    fun aWindowThatOverlapsTheNavigationBarLiftsTheKeysAboveIt() {
        assertEquals(126, paddingFor(126))
    }

    @Test
    fun aWindowClearOfTheNavigationBarKeepsItsSmallMargin() {
        assertEquals(31, paddingFor(0))
    }
}
