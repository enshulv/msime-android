/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.theme

import android.content.Context
import android.graphics.Color
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import app.msime.android.R
import app.msime.android.data.dataExecutor
import app.msime.android.home.SkinsActivity
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.skin.BuiltInTheme
import app.msime.android.skin.Look
import app.msime.android.skin.SkinChoice
import app.msime.android.testing.assertMatchesGolden
import java.lang.reflect.Modifier
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

private const val HALF = 0.5f

@RunWith(RobolectricTestRunner::class)
class BuiltInThemeTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val settings = SettingsStore(context).raw()

    private fun describe(palette: ThemeManager.Palette) = ThemeManager.Palette::class.java.declaredFields
        .filter { it.type == Int::class.javaPrimitiveType && !Modifier.isStatic(it.modifiers) }
        .sortedBy { it.name }
        .joinToString("") {
            it.isAccessible = true
            "  ${it.name}=${Integer.toHexString(it.getInt(palette))}\n"
        }

    private fun show(mode: String) {
        settings.edit().putString(SettingKeys.AppearanceThemeMode.STORAGE, mode).commit()
    }

    @Test
    fun everyBuiltInThemePaintsTheSameColoursInBothModes() {
        val dump = buildString {
            for (mode in listOf("light", "dark")) {
                show(mode)
                for (id in SettingKeys.AndroidKeyboardTheme.VALUES - "auto") {
                    SkinChoice.of(context).choose(mode == "dark", Look.Theme(id))
                    append("$mode $id\n")
                    append(describe(ThemeManager.keyboardPalette(context)))
                    append(
                        "  released background=${ThemeManager.releasedBackground(context)?.let(Integer::toHexString)}\n"
                    )
                }
            }
        }
        assertMatchesGolden("builtin-theme-colours", dump)
    }

    @Test
    fun theTableListsTheThemesOfTheSettingInItsOrder() {
        assertEquals(
            SettingKeys.AndroidKeyboardTheme.VALUES - ThemeManager.KB_THEME_AUTO,
            BuiltInTheme.entries.map {
                it.id
            }
        )
    }

    @Test
    fun theReleasedThemesKeepTheNamesTheOldAppStored() {
        assertEquals(
            mapOf("shuishan" to true, "light" to false, "paper" to false, "night" to true, "ink" to true),
            BuiltInTheme.entries.filter { it.released }.associate { it.id to it.dark }
        )
    }

    @Test
    fun aDarkThemeIsOneWithLightLettersOnItsKeys() {
        for (theme in BuiltInTheme.entries) {
            val letters = Color.luminance(ThemeManager.builtin(theme.id)!!.keyText)
            assertEquals(theme.id, theme.dark, letters > HALF)
        }
    }

    private fun texts(view: View): List<String> = listOfNotNull((view as? TextView)?.text?.toString()) +
        if (view is ViewGroup) (0 until view.childCount).flatMap { texts(view.getChildAt(it)) } else emptyList()

    private fun offered(mode: String): List<String> {
        show(mode)
        SettingsStore(context).raw().edit().remove(SettingKeys.AndroidKeyboardSkinDark.STORAGE)
            .remove(SettingKeys.AndroidKeyboardSkinLight.STORAGE).commit()
        val page = Robolectric.buildActivity(SkinsActivity::class.java).setup()
        val read = CountDownLatch(1)
        dataExecutor.execute { read.countDown() }
        assertTrue(read.await(10, TimeUnit.SECONDS))
        shadowOf(Looper.getMainLooper()).idle()
        val shown = texts(page.get().findViewById(android.R.id.content))
        page.pause().stop().destroy()
        return shown.subList(
            shown.indexOfFirst { it.startsWith("✓ ") } + 1,
            shown.indexOfLast { it == page.get().getString(R.string.skins_mine) }
        )
    }

    private fun assertOffered(light: List<String>, dark: List<String>) {
        assertEquals(light, offered("light"))
        assertEquals(dark, offered("dark"))
    }

    @Test
    fun theSkinsPageOffersAllColoursOfTheModeInOrder() {
        assertOffered(
            listOf("Material Light", "Pixel Light", "宣纸", "杨柳青", "秋桂", "浅色", "纸白"),
            listOf(
                "Material Dark", "Pixel Dark", "Nord Dark",
                "AMOLED 黑", "透明深色", "黛蓝", "水杉", "夜青", "墨"
            )
        )
    }

    @Test
    @Config(qualifiers = "en-rUS")
    fun theSkinsPageNamesThemInEnglish() {
        assertOffered(
            listOf(
                "Material Light",
                "Pixel Light",
                "Xuan paper",
                "Yangliuqing",
                "Autumn osmanthus",
                "Light",
                "Paper white"
            ),
            listOf(
                "Material Dark", "Pixel Dark", "Nord Dark",
                "AMOLED black", "Transparent dark", "Indigo", "Metasequoia", "Night teal", "Ink"
            )
        )
    }
}
