/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.settings

import app.msime.android.theme.ThemeManager
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SettingTypesTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val store get() = SettingsStore(context)

    private fun put(key: String, value: Any) = store.raw().edit().apply {
        if (value is String) putString(key, value) else putBoolean(key, value as Boolean)
    }.commit()

    @Test
    fun aValueOfTheWrongTypeReadsAsTheDefault() {
        put("key", "text")
        assertEquals(7, store.getInt("key", 7))
        assertEquals(true, store.getBool("key", true))
        assertEquals(7, store.raw().getInt("key", 7))
        assertEquals(7L, store.raw().getLong("key", 7L))
        assertEquals(1.5f, store.raw().getFloat("key", 1.5f))
        put("key", true)
        assertEquals("d", store.getString("key", "d"))
        assertEquals(null, store.getString("key", null))
        assertEquals(setOf("d"), store.raw().getStringSet("key", setOf("d")))
    }

    @Test
    fun aValueOfTheRightTypeStillReadsBack() {
        store.setInt("number", 3)
        store.setString("text", "x")
        assertEquals(3, store.getInt("number", 7))
        assertEquals("x", store.getString("text", null))
    }

    @Test
    fun themeReadsSurviveWrongTypes() {
        put(SettingKeys.AndroidThemeAuto.STORAGE, "yes")
        put(SettingKeys.AndroidThemeSeed.STORAGE, "red")
        put(SettingKeys.AppearanceThemeMode.STORAGE, true)
        assertEquals(SettingKeys.AndroidThemeAuto.DEFAULT, ThemeManager.isAuto(context))
        assertEquals(ThemeManager.DEFAULT_SEED, ThemeManager.manualSeed(context))
        assertEquals(SettingKeys.AppearanceThemeMode.read(null), ThemeManager.themeMode(context))
    }
}
