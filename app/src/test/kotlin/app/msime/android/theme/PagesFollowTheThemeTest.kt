/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.theme

import android.content.Context
import android.content.res.Configuration
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Looper
import android.util.TypedValue
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import app.msime.android.R
import app.msime.android.online.AiAccountActivity
import app.msime.android.settings.SettingKeys
import com.google.android.material.R as MaterialR
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.card.MaterialCardView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowBuild
import org.robolectric.util.ReflectionHelpers

private fun views(view: View): List<View> = listOf(view) + when (view) {
    is ViewGroup -> (0 until view.childCount).flatMap { views(view.getChildAt(it)) }
    else -> emptyList()
}

private fun Context.themed(attr: Int): Int {
    val value = TypedValue()
    assertTrue(theme.resolveAttribute(attr, value, true))
    return value.data
}

private fun MaterialToolbar.backgroundColour(): Int = when (val drawn = background) {
    is ColorDrawable -> drawn.color
    else -> (drawn as com.google.android.material.shape.MaterialShapeDrawable).fillColor!!.defaultColor
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-420dpi")
class PagesFollowTheThemeTest {
    private val recoloured: Context = ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.Theme_Msime)
        .also { it.theme.applyStyle(MaterialR.style.ThemeOverlay_Material3_Dark, true) }

    private fun home(): View = LayoutInflater.from(recoloured).inflate(R.layout.activity_home, null)

    @Test
    fun theTitleBarTakesItsColoursFromTheTheme() {
        val bar = views(home()).filterIsInstance<MaterialToolbar>().single()

        assertEquals(recoloured.themed(MaterialR.attr.colorSurface), bar.backgroundColour())
    }

    @Test
    fun theCardsOfTheHomePageLookLikeTheCardsOfTheSettingsPage() {
        val settingsCard = Ui.card(recoloured)
        val cards = views(home()).filterIsInstance<MaterialCardView>()

        assertTrue(cards.isNotEmpty())
        for (card in cards) {
            assertEquals(
                recoloured.themed(MaterialR.attr.colorSurfaceContainerLow),
                card.cardBackgroundColor.defaultColor
            )
            assertEquals(settingsCard.strokeWidth, card.strokeWidth)
            assertEquals(settingsCard.strokeColorStateList?.defaultColor, card.strokeColorStateList?.defaultColor)
            assertEquals(settingsCard.radius, card.radius, 0.5f)
        }
    }

    @Test
    fun theSectionTitleTakesTheAccentOfTheTheme() {
        val start = recoloured.getString(R.string.home_start)
        val title = views(home()).filterIsInstance<TextView>().single { it.text.toString() == start }

        assertEquals(recoloured.themed(androidx.appcompat.R.attr.colorPrimary), title.currentTextColor)
    }

    @Test
    fun theSystemBarsTakeTheSurfaceOfTheTheme() {
        assertEquals(
            recoloured.themed(MaterialR.attr.colorSurface),
            recoloured.themed(android.R.attr.statusBarColor)
        )
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-notnight-420dpi")
class AiAccountPageFollowsTheThemeSettingTest {
    @Test
    fun aDarkThemeChosenInTheSettingsReachesTheAiAccountPage() {
        val application = RuntimeEnvironment.getApplication()
        ThemeManager.prefs(application).edit()
            .putString(SettingKeys.AppearanceThemeMode.STORAGE, "dark")
            .putString(SettingKeys.AppearanceThemeSettings.STORAGE, "dark")
            .commit()

        val activity = Robolectric.buildActivity(AiAccountActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()

        val night = activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        assertEquals(Configuration.UI_MODE_NIGHT_YES, night)
    }
}

private fun assertReadable(where: String, text: Int, behind: Int) {
    val ratio = ColorUtils.calculateContrast(text, behind)
    assertTrue("$where is $ratio", ratio >= 4.5)
}

private fun assertStaticPageColoursAreReadable() {
    val context = ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.Theme_Msime)
    val pairs = listOf(
        MaterialR.attr.colorOnSurface to MaterialR.attr.colorSurface,
        MaterialR.attr.colorOnSurface to MaterialR.attr.colorSurfaceContainerLow,
        MaterialR.attr.colorOnSurfaceVariant to MaterialR.attr.colorSurface,
        MaterialR.attr.colorOnSurfaceVariant to MaterialR.attr.colorSurfaceContainerLow,
        androidx.appcompat.R.attr.colorPrimary to MaterialR.attr.colorSurface,
        androidx.appcompat.R.attr.colorPrimary to MaterialR.attr.colorSurfaceContainerLow,
        MaterialR.attr.colorOnPrimary to androidx.appcompat.R.attr.colorPrimary,
        MaterialR.attr.colorOnSecondaryContainer to MaterialR.attr.colorSecondaryContainer
    )
    for ((text, behind) in pairs) {
        val name =
            context.resources.getResourceEntryName(text) + " on " + context.resources.getResourceEntryName(behind)
        assertReadable(name, context.themed(text), context.themed(behind))
    }
}

private fun assertGeneratedPageColoursAreReadable() {
    val application = RuntimeEnvironment.getApplication()
    ThemeManager.setAuto(application, false)
    for (seed in ThemeManager.PRESET_COLORS) {
        ThemeManager.setManualSeed(application, seed)
        val palette = ThemeManager.palette(application)
        val name = Integer.toHexString(seed)
        for (behind in listOf(palette.surface, palette.surfaceContainerLow)) {
            assertReadable("$name text", palette.onSurface, behind)
            assertReadable("$name summary", palette.onSurfaceVariant, behind)
            assertReadable("$name accent", palette.primary, behind)
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-notnight-420dpi")
class LightPageContrastTest {
    @Test
    fun theBuiltInColoursAreReadable() = assertStaticPageColoursAreReadable()

    @Test
    fun theColoursGeneratedFromAChosenSeedAreReadable() = assertGeneratedPageColoursAreReadable()
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-night-420dpi")
class DarkPageContrastTest {
    @Test
    fun theBuiltInColoursAreReadable() = assertStaticPageColoursAreReadable()

    @Test
    fun theColoursGeneratedFromAChosenSeedAreReadable() = assertGeneratedPageColoursAreReadable()
}

private fun assertNothingFallsBackToTheLibraryColours() {
    val application = RuntimeEnvironment.getApplication()
    val app = ContextThemeWrapper(application, R.style.Theme_Msime)
    assertEquals(application.getColor(R.color.md_surface), app.themed(android.R.attr.colorBackground))
    val library = ContextThemeWrapper(application, MaterialR.style.Theme_Material3_DayNight_NoActionBar)
    val roles = listOf(
        android.R.attr.colorBackground,
        MaterialR.attr.colorSurfaceBright,
        MaterialR.attr.colorSurfaceDim,
        MaterialR.attr.colorSurfaceInverse,
        MaterialR.attr.colorOnSurfaceInverse,
        MaterialR.attr.colorPrimaryInverse
    )
    for (role in roles) {
        assertNotEquals(application.resources.getResourceEntryName(role), library.themed(role), app.themed(role))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-notnight-420dpi")
class LightPageBackgroundTest {
    @Test
    fun thePageBackgroundIsTheSurfaceOfTheApp() = assertNothingFallsBackToTheLibraryColours()

    @Test
    fun aPhoneThatCanRecolourItsPagesGivesTheKeyboardTheSystemAccentToo() {
        val application = RuntimeEnvironment.getApplication()
        ThemeManager.setKeyboardTheme(application, ThemeManager.KB_THEME_AUTO)
        ThemeManager.setAuto(application, false)
        val builtIn = ThemeManager.keyboardPalette(application).activeBackground
        ThemeManager.setAuto(application, true)

        assertEquals(application.getColor(android.R.color.system_accent1_500), ThemeManager.seed(application))
        assertNotEquals(builtIn, ThemeManager.keyboardPalette(application).activeBackground)
    }

    @Test
    fun aPhoneThatCannotRecolourItsPagesKeepsTheBuiltInColourOnTheKeyboardToo() {
        ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", Build.VERSION_CODES.S)
        ShadowBuild.setManufacturer("a maker without dynamic colour")
        val application = RuntimeEnvironment.getApplication()
        ThemeManager.setAuto(application, true)

        assertEquals(ThemeManager.DEFAULT_SEED, ThemeManager.seed(application))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-night-420dpi")
class DarkPageBackgroundTest {
    @Test
    fun thePageBackgroundIsTheSurfaceOfTheApp() = assertNothingFallsBackToTheLibraryColours()
}
