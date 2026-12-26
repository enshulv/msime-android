/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import app.msime.android.clipboard.ClipboardHistory
import app.msime.android.clipboard.ClipboardPanel
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsActivity
import app.msime.android.settings.SettingsStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ClipboardSurfaceTest {
    private val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
    private val settings = SettingsStore(activity)
    private val history = ClipboardHistory(activity).also {
        it.clear()
        it.add("之前复制的")
    }

    private fun shown(root: View): List<TextView> = when {
        root.visibility != View.VISIBLE -> emptyList()
        root is TextView -> listOf(root)
        root is ViewGroup -> (0 until root.childCount).flatMap { shown(root.getChildAt(it)) }
        else -> emptyList()
    }

    private fun panel() = ClipboardPanel(activity).also { it.show(history, settings) }

    @Test
    fun withRecordingOffThePanelSaysSoAndLeadsToTheSwitch() {
        val texts = shown(panel())

        assertTrue(texts.any { it.text.toString() == "剪贴板历史没有打开" })
        assertFalse(texts.any { it.text.toString() == "之前复制的" })
        texts.single { it.text.toString() == "去打开" }.performClick()

        val opened = shadowOf(activity).nextStartedActivity
        assertEquals(SettingsActivity::class.java.name, opened.component?.className)
        assertEquals("DATA", opened.getStringExtra(SettingsActivity.EXTRA_PAGE))
        assertEquals("utility.clipboard_history", opened.getStringExtra(SettingsActivity.EXTRA_ANCHOR))
    }

    @Test
    fun withRecordingOnThePanelListsTheHistory() {
        settings.setBool(SettingKeys.UtilityClipboardHistory.STORAGE, true)

        val texts = shown(panel())

        assertTrue(texts.any { it.text.toString() == "之前复制的" })
        assertFalse(texts.any { it.text.toString() == "去打开" })
    }

    @Test
    fun historyLeftFromBeforeOffersClearingWhileRecordingIsOff() {
        assertTrue(shown(panel()).any { it.text.toString() == "清空" })

        history.clear()

        assertFalse(shown(panel()).any { it.text.toString() == "清空" })
    }
}
