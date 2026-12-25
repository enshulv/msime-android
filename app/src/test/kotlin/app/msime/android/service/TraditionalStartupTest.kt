/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.content.Intent
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import app.msime.android.data.AppStartup
import app.msime.android.settings.ScriptDisplay
import app.msime.android.settings.SettingsActivity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN", application = AppStartup::class)
class TraditionalStartupTest {
    @After
    fun forgetTheConverter() {
        ScriptDisplay.converter = null
        ScriptDisplay.loader = null
    }

    private fun descendants(view: View): Sequence<View> = sequence {
        yield(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) yieldAll(descendants(view.getChildAt(i)))
    }

    private fun open(): SettingsActivity {
        val intent = Intent(application, SettingsActivity::class.java)
            .putExtra(SettingsActivity.EXTRA_PAGE, "CANDIDATES")
        val screen = Robolectric.buildActivity(SettingsActivity::class.java, intent).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        return screen
    }

    @Test
    fun theManifestStartsTheClassThatRegistersTheConverter() {
        val declared = application.packageManager.getApplicationInfo(application.packageName, 0).className
        assertEquals(AppStartup::class.java.name, declared)
    }

    @Test
    fun theSwitchConvertsWithTheConverterTheApplicationRegisters() {
        ScriptDisplay.converter = null
        settingsPreferences().edit().putBoolean("appearance.settings_traditional", true).commit()
        open()
        var waited = 0
        while (ScriptDisplay.converter == null) {
            assertTrue("no converter was loaded", waited++ < 600)
            Thread.sleep(50)
        }
        val texts = descendants(open().window.decorView).filterIsInstance<TextView>().map { it.text.toString() }
            .toList()
        assertTrue(texts.toString(), texts.any { "詞庫" in it })
    }
}
