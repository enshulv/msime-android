/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.home

import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import app.msime.android.panels.ToolDrawable
import app.msime.android.panels.ToolIcon
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.ToolbarSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN")
class ToolbarSettingsActivityTest {
    private fun View.all(): List<View> = listOf(this) +
        (this as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { g.getChildAt(it).all() } }.orEmpty()

    @Test
    fun bothPagesAreListedAsSettingsEntries() {
        val app = RuntimeEnvironment.getApplication()
        val entries = app.packageManager
            .queryIntentActivities(Intent("app.msime.android.action.SETTINGS_ENTRY").setPackage(app.packageName), 0)
            .map { it.activityInfo.name.substringAfterLast('.') }
        assertTrue(entries.containsAll(listOf("SwipeSymbolsActivity", "ToolbarSettingsActivity")))
    }

    @Test
    fun editsOnTheToolbarPageAreStored() {
        val screen = Robolectric.buildActivity(ToolbarSettingsActivity::class.java).setup().get()
        screen.window.decorView.all().first { it.contentDescription == "单手模式" }.performClick()
        assertEquals(
            listOf("clipboard", "emoji", "phrases", "trad", "one_handed"),
            ToolbarSettings(SettingsStore(screen)).toolbarItems()
        )
    }

    @Test
    fun theToolbarPageShowsTheCurrentStatesAndFollowsThemOnReturn() {
        val controller = Robolectric.buildActivity(ToolbarSettingsActivity::class.java).setup()
        val screen = controller.get()
        fun scripts() = screen.window.decorView.all()
            .mapNotNull { ((it as? ImageView)?.drawable as? ToolDrawable)?.icon }
            .filterIsInstance<ToolIcon.Glyph>()
            .map { screen.getString(it.text) }
            .filter { it == "简" || it == "繁" }
        assertEquals(listOf("简", "简"), scripts())
        controller.pause()
        SettingsStore(screen).setBool(SettingKeys.InputCharacterSet.STORAGE, true)
        controller.resume()
        assertEquals(listOf("繁", "繁"), scripts())
    }
}
