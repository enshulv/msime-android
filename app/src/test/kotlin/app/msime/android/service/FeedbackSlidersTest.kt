/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.content.Intent
import android.os.Looper
import android.os.Vibrator
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.SeekBar
import android.widget.TextView
import app.msime.android.keyboard.KeySamples
import app.msime.android.keyboard.KeySamplesInUse
import app.msime.android.keyboard.SoundEffect
import app.msime.android.settings.SettingPage
import app.msime.android.settings.SettingsActivity
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.ui.SliderScale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-420dpi")
class FeedbackSlidersTest {
    private val application = RuntimeEnvironment.getApplication()
    private val stored = SettingsStore(application).raw()
    private val played = mutableListOf<Int>()
    private lateinit var screen: SettingsActivity

    @After
    fun forgetTheSamples() {
        KeySamplesInUse.current = null
    }

    private fun open(page: SettingPage = SettingPage.KEYBOARD) {
        KeySamplesInUse.current = object : KeySamples {
            override fun play(effect: SoundEffect, volume: Int): Boolean {
                played.add(volume)
                return true
            }
        }
        val intent = Intent(application, SettingsActivity::class.java)
            .putExtra(SettingsActivity.EXTRA_PAGE, page.name)
        screen = Robolectric.buildActivity(SettingsActivity::class.java, intent).setup().visible().get()
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun descendants(view: View): Sequence<View> = sequence {
        yield(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) yieldAll(descendants(view.getChildAt(i)))
    }

    private fun row(key: String) =
        descendants(screen.findViewById(android.R.id.content)).first { it.tag == key } as ViewGroup

    private fun bar(key: String) = descendants(row(key)).filterIsInstance<SeekBar>().single()

    private fun texts(key: String) = descendants(row(key)).filterIsInstance<TextView>()
        .filter { it.visibility == View.VISIBLE }.map { it.text.toString() }.toList()

    private fun drag(key: String, progress: Int) {
        val bar = bar(key)
        val listener = shadowOf(bar).onSeekBarChangeListener
        listener.onStartTrackingTouch(bar)
        bar.progress = progress
        listener.onProgressChanged(bar, progress, true)
        listener.onStopTrackingTouch(bar)
        shadowOf(Looper.getMainLooper()).idle()
    }

    private val vibrator get() = application.getSystemService(Vibrator::class.java)

    @Test
    fun theFeedbackSettingsAreSlidersStartingAtFollowingTheSystem() {
        open()
        for ((key, end) in mapOf(
            "android.sound_volume" to "大",
            "android.vibrate_amplitude" to "大",
            "android.vibrate_ms" to "长",
            "android.vibrate_long_ms" to "长"
        )) {
            assertEquals(key, 0, bar(key).progress)
            assertTrue(key, texts(key).containsAll(listOf("跟随系统", end)))
            assertFalse(key, "默认" in texts(key))
        }
        assertEquals("跟随系统", bar("android.sound_volume").stateDescription.toString())
    }

    @Test
    fun theLongPressDelayRestsInTheMiddleBetweenShortAndLong() {
        open()
        assertEquals(SliderScale.MIDDLE, bar("android.long_press_delay").progress)
        assertTrue(texts("android.long_press_delay").containsAll(listOf("短", "默认", "长")))
        drag("android.long_press_delay", 0)
        assertEquals(100, stored.getInt("long_press_delay", -1))
        drag("android.long_press_delay", SliderScale.MAX)
        assertEquals(700, stored.getInt("long_press_delay", -1))
    }

    @Test
    fun storedValuesKeepTheirPlaceAndAreNotRewritten() {
        stored.edit().putInt("sound_volume", 42).putInt("vibrate_ms", 33).putInt("long_press_delay", 150).commit()
        open()
        assertTrue(bar("android.long_press_delay").progress < SliderScale.MIDDLE)
        assertTrue(bar("android.sound_volume").stateDescription.toString().contains("42"))
        assertEquals(42, stored.getInt("sound_volume", -1))
        assertEquals(33, stored.getInt("vibrate_ms", -1))
        assertEquals(150, stored.getInt("long_press_delay", -1))
    }

    @Test
    fun aScreenReaderStepsTheVolumeFromFollowingTheSystem() {
        open()
        bar("android.sound_volume").performAccessibilityAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD, null)
        assertEquals(5, stored.getInt("sound_volume", -1))
    }

    @Test
    fun lettingGoOfTheVolumePlaysAClickAtThatVolume() {
        open()
        drag("android.sound_volume", SliderScale.MAX)
        assertEquals(listOf(100), played)
    }

    @Test
    fun aMutedKeyboardStaysQuietWhileTheVolumeIsSet() {
        stored.edit().putInt("sound_mode", SettingsStore.FEEDBACK_DISABLED).commit()
        open()
        drag("android.sound_volume", SliderScale.MAX)
        assertEquals(emptyList<Int>(), played)
    }

    @Test
    fun lettingGoOfADurationVibratesForThatLong() {
        open()
        drag("android.vibrate_ms", SliderScale.MAX)
        assertEquals(100L, shadowOf(vibrator).milliseconds)
    }

    @Test
    fun theVibrationSwitchSilencesTheTry() {
        stored.edit().putInt("haptic_mode", SettingsStore.FEEDBACK_DISABLED).commit()
        open()
        drag("android.vibrate_ms", SliderScale.MAX)
        assertEquals(0L, shadowOf(vibrator).milliseconds)
    }
}
