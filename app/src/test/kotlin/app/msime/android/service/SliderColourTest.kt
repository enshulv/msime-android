/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.os.Bundle
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.SeekBar
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import app.msime.android.R
import app.msime.android.settings.SettingPage
import app.msime.android.settings.SettingsActivity
import app.msime.android.theme.ThemeManager
import app.msime.android.theme.Ui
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-420dpi")
class SliderColourTest {
    private val application = RuntimeEnvironment.getApplication()

    private fun descendants(view: View): Sequence<View> = sequence {
        yield(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) yieldAll(descendants(view.getChildAt(i)))
    }

    private fun followTheSystem() {
        ShadowBuild.setManufacturer("Google")
        ThemeManager.setAuto(application, true)
        application.registerActivityLifecycleCallbacks(
            object : Application.ActivityLifecycleCallbacks by NoCallbacks {
                override fun onActivityPreCreated(activity: Activity, savedInstanceState: Bundle?) {
                    activity.theme.applyStyle(
                        com.google.android.material.R.style.ThemeOverlay_Material3_DynamicColors_DayNight,
                        true
                    )
                }
            }
        )
    }

    private fun assertSliderStandsOut(dynamic: Boolean = false) {
        if (dynamic) followTheSystem()
        val intent = Intent(application, SettingsActivity::class.java)
            .putExtra(SettingsActivity.EXTRA_PAGE, SettingPage.APPEARANCE.name)
        val screen = Robolectric.buildActivity(SettingsActivity::class.java, intent).setup().visible().get()
        shadowOf(Looper.getMainLooper()).idle()
        if (dynamic) {
            assertNotEquals(
                ContextCompat.getColor(screen, R.color.md_primary),
                Ui.attrColor(screen, androidx.appcompat.R.attr.colorPrimary)
            )
        }
        val row = descendants(screen.findViewById(android.R.id.content)).first { it.tag == "android.key_radius" }
        val bar = descendants(row).filterIsInstance<SeekBar>().single()
        val card = generateSequence(row.parent) { it.parent }.filterIsInstance<MaterialCardView>().first()
            .cardBackgroundColor.defaultColor
        val accent = Ui.attrColor(screen, androidx.appcompat.R.attr.colorPrimary)
        val ahead = Ui.attrColor(screen, com.google.android.material.R.attr.colorSecondaryContainer)
        assertEquals(accent, bar.thumbTintList?.defaultColor)
        assertEquals(accent, bar.progressTintList?.defaultColor)
        assertEquals(ahead, bar.progressBackgroundTintList?.defaultColor)
        val passed = ColorUtils.calculateContrast(accent, card)
        val remaining = ColorUtils.calculateContrast(ahead, card)
        assertTrue("passed $passed", passed >= 3.0)
        assertTrue("ahead $remaining", remaining >= 1.2 && remaining < passed)
    }

    @Test
    fun lightTheme() = assertSliderStandsOut()

    @Test
    fun darkTheme() {
        RuntimeEnvironment.setQualifiers("+night")
        assertSliderStandsOut()
    }

    @Test
    fun systemColoursLight() {
        assertSliderStandsOut(dynamic = true)
    }

    @Test
    fun systemColoursDark() {
        RuntimeEnvironment.setQualifiers("+night")
        assertSliderStandsOut(dynamic = true)
    }

    private object NoCallbacks : Application.ActivityLifecycleCallbacks {
        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit

        override fun onActivityStarted(activity: Activity) = Unit

        override fun onActivityResumed(activity: Activity) = Unit

        override fun onActivityPaused(activity: Activity) = Unit

        override fun onActivityStopped(activity: Activity) = Unit

        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit

        override fun onActivityDestroyed(activity: Activity) = Unit
    }
}
