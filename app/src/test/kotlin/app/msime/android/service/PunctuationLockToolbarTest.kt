/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.view.View
import android.view.ViewGroup
import app.msime.android.R
import app.msime.android.core.MsimeInputService
import app.msime.android.panels.ToolbarView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h800dp-mdpi")
class PunctuationLockToolbarTest {
    private fun View.all(): List<View> = listOf(this) +
        (this as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { g.getChildAt(it).all() } }.orEmpty()

    private fun ServiceHarness.button(name: String): View {
        val root = MsimeInputService::class.java.getDeclaredField("rootView")
            .also { it.isAccessible = true }
            .get(service) as View
        return root.findViewById<ToolbarView>(R.id.toolbar).all().first { it.contentDescription == name }
    }

    @Test
    fun theLockedPunctuationButtonSaysSoAndChangesNothing() {
        settingsPreferences().edit()
            .putString("android.toolbar_items", "punct")
            .putString("input.punctuation_lock", "english")
            .putBoolean("android.chinese_punctuation", true)
            .commit()
        val harness = ServiceHarness()
        harness.button("中英标点").performClick()
        assertEquals("标点已锁定", ShadowToast.getTextOfLatestToast())
        assertTrue(settingsPreferences().getBoolean("android.chinese_punctuation", false))
    }
}
