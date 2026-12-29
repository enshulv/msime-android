/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import app.msime.android.R
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val MARKS = "android.nine_key_marks"

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NineKeyMarksServiceTest {
    private fun harness(stored: String? = null): ServiceHarness {
        val edit = settingsPreferences().edit()
            .putInt(SettingKeys.AndroidKeyboardType.STORAGE, SettingsStore.KEYBOARD_9)
        if (stored != null) edit.putString(MARKS, stored)
        edit.commit()
        return ServiceHarness()
    }

    private fun ServiceHarness.column(): List<TextView> {
        val column = rootView.findViewById<ViewGroup>(R.id.reading_column)
        fun texts(view: View): List<TextView> = if (view is TextView) {
            listOf(view)
        } else {
            (view as ViewGroup).let { group -> (0 until group.childCount).flatMap { texts(group.getChildAt(it)) } }
        }
        return texts(column)
    }

    private fun ServiceHarness.shown() = column().map { it.text.toString() }

    @Test
    fun theColumnShowsTheSixUsualMarksUntilChanged() {
        assertEquals(listOf("，", "。", "？", "！", "：", "、"), harness().shown())
    }

    @Test
    fun theColumnShowsTheChosenMarksInTheirOrderAndTypesThem() {
        val keyboard = harness("～\n……\n@\n:-)")
        assertEquals(listOf("～", "……", "@", ":-)"), keyboard.shown())
        keyboard.column()[3].performClick()
        keyboard.column()[1].performClick()
        assertEquals(listOf(":-)", "……"), keyboard.committed)
    }

    @Test
    fun anOverlongOrRepeatedStoredMarkIsNotShown() {
        val keyboard = harness("～\nabcde\n\n～\n😀😀😀😀")
        assertEquals(listOf("～", "😀😀😀😀"), keyboard.shown())
    }

    @Test
    fun noMoreThanTwentyMarksAreShown() {
        val keyboard = harness((1..25).joinToString("\n") { "a$it" })
        assertEquals((1..20).map { "a$it" }, keyboard.shown())
    }
}
