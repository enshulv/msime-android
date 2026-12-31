/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.content.Intent
import android.os.Looper
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.SeekBar
import android.widget.TextView
import app.msime.android.R
import app.msime.android.settings.SettingPage
import app.msime.android.settings.SettingsActivity
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.ui.SliderScale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
class AppearanceSlidersTest {
    private val application = RuntimeEnvironment.getApplication()
    private val stored = SettingsStore(application).raw()
    private lateinit var screen: SettingsActivity

    private fun open(page: SettingPage = SettingPage.APPEARANCE) {
        val intent = Intent(application, SettingsActivity::class.java)
            .putExtra(SettingsActivity.EXTRA_PAGE, page.name)
        screen = Robolectric.buildActivity(SettingsActivity::class.java, intent).setup().get()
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

    private fun said(key: String) = bar(key).stateDescription.toString()

    private fun reset(key: String) = descendants(row(key)).filterIsInstance<TextView>()
        .firstOrNull { it.text.toString() == application.getString(R.string.slider_reset) && it.isShown }

    private fun begin(bar: SeekBar) = shadowOf(bar).onSeekBarChangeListener.onStartTrackingTouch(bar)

    private fun move(bar: SeekBar, progress: Int) {
        bar.progress = progress
        shadowOf(bar).onSeekBarChangeListener.onProgressChanged(bar, progress, true)
    }

    private fun end(bar: SeekBar) = shadowOf(bar).onSeekBarChangeListener.onStopTrackingTouch(bar)

    private fun drag(key: String, progress: Int) {
        val bar = bar(key)
        begin(bar)
        move(bar, progress)
        end(bar)
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun everySizeAndSpacingIsASliderRestingInTheMiddleAtItsDefault() {
        open()
        for (key in APPEARANCE_SLIDERS) {
            assertEquals(key, SliderScale.MIDDLE, bar(key).progress)
            assertNull(key, reset(key))
        }
    }

    @Test
    fun theSizeAndSpacingGroupLeadsTheAppearancePageAndTheHeightLeftTheKeyboardPage() {
        open()
        val order = descendants(screen.findViewById(android.R.id.content)).mapNotNull { it.tag as? String }.toList()
        assertEquals(APPEARANCE_SLIDERS, order.filter { it in APPEARANCE_SLIDERS })
        assertTrue(order.indexOf("android.key_radius") < order.indexOf("appearance.theme_mode"))
        open(SettingPage.KEYBOARD)
        assertFalse(descendants(screen.findViewById(android.R.id.content)).any { it.tag == HEIGHT })
    }

    @Test
    fun aSliderShowsNoExplanationAndSpeaksItsName() {
        open()
        val shown = texts("android.key_radius")
        assertEquals(listOf("按键圆角", "小", "默认", "大"), shown)
        assertEquals("按键圆角", bar("android.key_radius").contentDescription.toString())
    }

    @Test
    fun theScaleShowsSmallDefaultAndLargeAndNoNumbers() {
        stored.edit().putInt("android.key_radius", 12).putInt("android.candidate_bar_height", 150).commit()
        open()
        for (key in APPEARANCE_SLIDERS) {
            val shown = texts(key)
            assertTrue(key, shown.containsAll(listOf("小", "默认", "大")))
            assertFalse(key, shown.any { text -> text.any(Char::isDigit) })
        }
    }

    @Test
    fun theEndsOfEachSliderWriteTheSmallestAndLargestValues() {
        open()
        val ends = mapOf(
            "appearance.font_size" to (14 to 28),
            "android.key_h_margin" to (-2 to 5),
            "android.key_v_margin" to (-3 to 7),
            "android.key_radius" to (0 to 24),
            "android.key_size" to (80 to 110),
            "android.key_letter_size" to (70 to 130),
            "android.key_label_size" to (70 to 130),
            "android.candidate_bar_height" to (80 to 150)
        )
        for ((key, range) in ends) {
            val storage = storageOf(key)
            drag(key, 0)
            assertEquals(key, range.first, stored.getInt(storage, Int.MIN_VALUE))
            drag(key, SliderScale.MAX)
            assertEquals(key, range.second, stored.getInt(storage, Int.MIN_VALUE))
        }
    }

    @Test
    fun nothingIsWrittenUntilTheFingerLifts() {
        open()
        val bar = bar("android.key_radius")
        begin(bar)
        move(bar, SliderScale.MAX)
        assertFalse(stored.contains("android.key_radius"))
        assertTrue(said("android.key_radius").contains("24"))
        end(bar)
        assertEquals(24, stored.getInt("android.key_radius", -1))
    }

    @Test
    fun comingBackToWhereItStartedWritesNothing() {
        open()
        val bar = bar("android.key_radius")
        begin(bar)
        move(bar, SliderScale.MAX)
        move(bar, SliderScale.MIDDLE)
        end(bar)
        assertFalse(stored.contains("android.key_radius"))
    }

    @Test
    fun aStoredValueBetweenTheStepsIsShownAsItIsAndLeftAlone() {
        stored.edit().putInt("android.candidate_bar_height", 137).putInt("key_h_margin", 6).commit()
        open()
        assertTrue(said("android.candidate_bar_height").contains("137%"))
        val height = bar("android.candidate_bar_height")
        begin(height)
        end(height)
        assertEquals(137, stored.getInt("android.candidate_bar_height", -1))
        assertEquals(6, stored.getInt("key_h_margin", -1))
    }

    @Test
    fun aStoredGapPastTheSliderRestsAtTheRightEndAndIsKept() {
        stored.edit().putInt("key_h_margin", 12).putInt("key_v_margin", 12).commit()
        open()
        for (key in listOf("android.key_h_margin", "android.key_v_margin")) {
            assertEquals(key, SliderScale.MAX, bar(key).progress)
            begin(bar(key))
            end(bar(key))
        }
        assertEquals(12, stored.getInt("key_h_margin", -1))
        assertEquals(12, stored.getInt("key_v_margin", -1))
    }

    @Test
    fun theRestoreButtonAppearsAwayFromTheDefaultAndPutsItBack() {
        stored.edit().putInt("android.key_radius", 12).commit()
        open()
        val button = reset("android.key_radius")!!
        button.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(6, stored.getInt("android.key_radius", -1))
        assertEquals(SliderScale.MIDDLE, bar("android.key_radius").progress)
        assertNull(reset("android.key_radius"))
    }

    @Test
    fun aScreenReaderHearsTheCurrentStepInWords() {
        stored.edit().putInt("key_h_margin", 2).commit()
        open()
        val words = application.getString(R.string.slider_gap_wider, 4)
        assertEquals(words, said("android.key_h_margin"))
        assertTrue(bar("android.key_h_margin").contentDescription.toString().startsWith("按键左右间距"))
    }

    @Test
    fun aScreenReaderStepsOneValueAtATimeAndWritesIt() {
        open()
        val bar = bar("appearance.font_size")
        bar.performAccessibilityAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD, null)
        assertEquals(21, stored.getInt("appearance.font_size", -1))
        bar.performAccessibilityAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD, null)
        bar.performAccessibilityAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD, null)
        assertEquals(19, stored.getInt("appearance.font_size", -1))
    }

    @Test
    fun arrivingAtTheDefaultSnapsAndTicks() {
        stored.edit().putInt("android.key_radius", 12).commit()
        open()
        val bar = bar("android.key_radius")
        begin(bar)
        move(bar, SliderScale.MIDDLE + 5)
        assertEquals(SliderScale.MIDDLE, bar.progress)
        assertEquals(HapticFeedbackConstants.CLOCK_TICK, shadowOf(bar).lastHapticFeedbackPerformed())
    }

    @Test
    fun theAppsVibrationSwitchSilencesTheTick() {
        stored.edit().putInt(
            "android.key_radius",
            12
        ).putInt("haptic_mode", SettingsStore.FEEDBACK_DISABLED).commit()
        open()
        val bar = bar("android.key_radius")
        begin(bar)
        move(bar, SliderScale.MIDDLE)
        assertEquals(-1, shadowOf(bar).lastHapticFeedbackPerformed())
    }

    @Test
    fun theAutomaticKeyboardHeightIsStoredAsZeroInTheMiddle() {
        stored.edit().putInt("keyboard_height_percent", 45).commit()
        open()
        assertTrue(bar(HEIGHT).progress > SliderScale.MIDDLE)
        drag(HEIGHT, SliderScale.MIDDLE)
        assertEquals(0, stored.getInt("keyboard_height_percent", -1))
        drag(HEIGHT, 0)
        assertTrue(stored.getInt("keyboard_height_percent", -1) in 1 until 30)
        drag(HEIGHT, SliderScale.MAX)
        assertTrue(stored.getInt("keyboard_height_percent", -1) in 34..40)
    }

    @Test
    fun theBottomLiftStartsAtNoneAndGoesToSixty() {
        open()
        val lift = "android.keyboard_bottom_lift"
        assertEquals(0, bar(lift).progress)
        assertNull(reset(lift))
        assertEquals("不抬高", said(lift))
        drag(lift, SliderScale.MAX)
        assertEquals(60, stored.getInt(lift, -1))
        assertEquals("抬高 60 dp", said(lift))
        val order = descendants(screen.findViewById(android.R.id.content)).mapNotNull { it.tag as? String }.toList()
        assertEquals(listOf(HEIGHT, lift, "appearance.font_size"), order.filter { it.startsWith("a") }.take(3))
    }

    @Test
    fun theValuesAreReadBackWhenThePageComesBack() {
        open()
        stored.edit().putInt("android.key_radius", 0).commit()
        screen.javaClass.getDeclaredMethod("onResume").apply { isAccessible = true }.invoke(screen)
        assertEquals(0, bar("android.key_radius").progress)
    }

    private fun storageOf(key: String) = when (key) {
        "android.key_h_margin" -> "key_h_margin"
        "android.key_v_margin" -> "key_v_margin"
        "android.key_radius" -> "android.key_radius"
        else -> key
    }

    private companion object {
        const val HEIGHT = "android.keyboard_height_percent"
        val APPEARANCE_SLIDERS = listOf(
            "android.keyboard_height_percent",
            "appearance.font_size",
            "android.candidate_bar_height",
            "android.key_h_margin",
            "android.key_v_margin",
            "android.key_radius",
            "android.key_size",
            "android.key_letter_size",
            "android.key_label_size"
        )
    }
}
