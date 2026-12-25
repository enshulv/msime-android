/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.settings

import android.content.Context
import app.msime.android.theme.ThemeManager
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class WrongTypeSettingsTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    private fun restore(key: String, value: String) =
        context.getSharedPreferences("msime_settings", Context.MODE_PRIVATE).edit().putString(key, value).commit()

    @Test
    fun aRestoredValueOfTheWrongTypeReadsAsTheDefault() {
        restore(SettingKeys.AndroidKeyboardType.STORAGE, "nine")
        restore(SettingKeys.AndroidKeyRadius.STORAGE, "round")
        restore(SettingKeys.AndroidKeyBorder.STORAGE, "yes")
        assertEquals(SettingKeys.AndroidKeyboardType.DEFAULT, SettingsStore(context).keyboardType())
        assertEquals(SettingKeys.AndroidKeyRadius.DEFAULT, ThemeManager.keyRadiusDp(context))
        assertEquals(SettingKeys.AndroidKeyBorder.DEFAULT, ThemeManager.keyBorder(context))
        val stored = context.getSharedPreferences("msime_settings", Context.MODE_PRIVATE).all
        assertEquals("round", stored[SettingKeys.AndroidKeyRadius.STORAGE])
    }
}
