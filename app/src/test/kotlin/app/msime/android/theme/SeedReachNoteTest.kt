/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.theme

import android.content.Intent
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import app.msime.android.settings.SettingsActivity
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowBuild

private const val NOTE = "这台手机上页面不能换色，手选颜色只用在键盘上。"

private fun texts(view: View): List<String> = when (view) {
    is TextView -> listOf(view.text.toString())
    is ViewGroup -> (0 until view.childCount).flatMap { texts(view.getChildAt(it)) }
    else -> emptyList()
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-420dpi")
class SeedReachNoteTest {
    private fun appearancePage(manufacturer: String): List<String> {
        ShadowBuild.setManufacturer(manufacturer)
        val intent = Intent(RuntimeEnvironment.getApplication(), SettingsActivity::class.java)
            .putExtra(SettingsActivity.EXTRA_PAGE, "APPEARANCE")
            .putExtra(SettingsActivity.EXTRA_ADVANCED, true)
        val activity = Robolectric.buildActivity(SettingsActivity::class.java, intent).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        return texts(activity.window.decorView)
    }

    @Test
    @Config(sdk = [29])
    fun aPhoneThatCannotRecolourItsPagesSaysWhereTheChosenColourGoes() =
        assertEquals(1, appearancePage("a maker without dynamic colour").count { it == NOTE })

    @Test
    fun aPhoneThatRecoloursItsPagesSaysNothingAboutIt() = assertEquals(0, appearancePage("Google").count { it == NOTE })
}
