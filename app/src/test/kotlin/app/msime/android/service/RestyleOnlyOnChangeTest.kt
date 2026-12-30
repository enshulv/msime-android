/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.os.Looper
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import app.msime.android.R
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.SettingsTransfer
import java.io.File
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-port-notnight-mdpi")
class RestyleOnlyOnChangeTest {
    private val harness = ServiceHarness()

    private fun toolbarButton(): View = harness.rootView.findViewById<ViewGroup>(R.id.toolbar).getChildAt(0)

    private fun popUp() {
        harness.enterField(InputType.TYPE_CLASS_TEXT)
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun assertRestyledBy(change: () -> Unit) {
        popUp()
        val before = toolbarButton()
        change()
        popUp()
        assertNotSame(before, toolbarButton())
    }

    @Test
    fun showingAgainWithNothingChangedKeepsTheBuiltViews() {
        popUp()
        val before = toolbarButton()
        popUp()
        harness.service.onStartInputView(harness.service.currentInputEditorInfo, true)
        assertSame(before, toolbarButton())
    }

    @Test
    fun aChangedSettingRestylesAtTheNextShow() = assertRestyledBy {
        settingsPreferences().edit().putInt(SettingKeys.AndroidKeyRadius.STORAGE, 2).commit()
    }

    @Test
    fun aChangedSkinRestylesAtTheNextShow() = assertRestyledBy {
        settingsPreferences().edit()
            .putString(SettingKeys.AndroidKeyboardSkinLight.STORAGE, "theme:ocean").commit()
    }

    @Test
    fun nightModeRestylesAtTheNextShow() = assertRestyledBy {
        RuntimeEnvironment.setQualifiers("+night")
    }

    @Test
    fun turningTheScreenRestylesAtTheNextShow() = assertRestyledBy {
        RuntimeEnvironment.setQualifiers("+land")
    }

    @Test
    fun aDifferentFontScaleRestylesAtTheNextShow() = assertRestyledBy {
        RuntimeEnvironment.setFontScale(1.3f)
    }

    @Test
    fun aFontFileThatChangesRestylesAtTheNextShow() = assertRestyledBy {
        File(harness.service.filesDir, "fonts").apply { mkdirs() }.resolve("added.ttf").writeText("x")
    }

    @Test
    fun anImportedBackupRestylesAtTheNextShow() {
        settingsPreferences().edit().putInt(SettingKeys.AndroidKeyRadius.STORAGE, 2).commit()
        val transfer = SettingsTransfer(SettingsStore(application), { it() })
        val backup = transfer.export()
        settingsPreferences().edit().putInt(SettingKeys.AndroidKeyRadius.STORAGE, 9).commit()
        assertRestyledBy { checkNotNull(transfer.restore(backup)) }
    }
}
