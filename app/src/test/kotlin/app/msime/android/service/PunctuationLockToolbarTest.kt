/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.view.View
import android.view.ViewGroup
import app.msime.android.R
import app.msime.android.panels.ToolbarView
import app.msime.android.settings.SettingKeys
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
        val root = rootView
        return root.findViewById<ToolbarView>(R.id.toolbar).all().first {
            it.contentDescription?.toString()?.substringBefore('，') ==
                name
        }
    }

    @Test
    fun theLockedPunctuationButtonSaysSoAndChangesNothing() {
        settingsPreferences().edit()
            .putString(SettingKeys.AndroidToolbarItems.STORAGE, "punct")
            .putString("input.punctuation_lock", "english")
            .putBoolean(SettingKeys.AndroidChinesePunctuation.STORAGE, true)
            .commit()
        val harness = ServiceHarness()
        harness.button("中英标点").performClick()
        assertEquals("标点已锁定", ShadowToast.getTextOfLatestToast())
        assertTrue(settingsPreferences().getBoolean(SettingKeys.AndroidChinesePunctuation.STORAGE, false))
    }
}
