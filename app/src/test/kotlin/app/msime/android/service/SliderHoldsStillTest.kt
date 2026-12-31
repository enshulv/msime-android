/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.content.Intent
import android.graphics.Rect
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.ScrollView
import android.widget.SeekBar
import app.msime.android.R
import app.msime.android.keyboard.KeyboardView
import app.msime.android.settings.SettingPage
import app.msime.android.settings.SettingsActivity
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.ui.SliderScale
import java.time.Duration
import org.junit.Assert.assertEquals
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
class SliderHoldsStillTest {
    private val application = RuntimeEnvironment.getApplication()
    private val stored = SettingsStore(application).raw()
    private lateinit var screen: SettingsActivity

    private fun open() {
        val intent = Intent(application, SettingsActivity::class.java)
            .putExtra(SettingsActivity.EXTRA_PAGE, SettingPage.APPEARANCE.name)
        screen = Robolectric.buildActivity(SettingsActivity::class.java, intent).setup().visible().get()
        settle()
    }

    private fun settle() {
        val root = screen.window.decorView
        val metrics = screen.resources.displayMetrics
        repeat(2) {
            shadowOf(Looper.getMainLooper()).idle()
            root.measure(
                View.MeasureSpec.makeMeasureSpec(metrics.widthPixels, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(metrics.heightPixels, View.MeasureSpec.EXACTLY)
            )
            root.layout(0, 0, metrics.widthPixels, metrics.heightPixels)
            root.viewTreeObserver.dispatchOnPreDraw()
        }
    }

    private fun descendants(view: View): Sequence<View> = sequence {
        yield(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) yieldAll(descendants(view.getChildAt(i)))
    }

    private fun row(key: String) =
        descendants(screen.findViewById(android.R.id.content)).first { it.tag == key } as ViewGroup

    private fun bar(key: String) = descendants(row(key)).filterIsInstance<SeekBar>().single()

    private fun bring(key: String) {
        val scroll = screen.findViewById<ScrollView>(R.id.settings_scroll)
        val target = row(key)
        val rect = Rect()
        target.getDrawingRect(rect)
        scroll.offsetDescendantRectToMyCoords(target, rect)
        scroll.scrollTo(0, rect.top)
        settle()
    }

    private fun place(view: View) = IntArray(2).also(view::getLocationInWindow).toList()

    private fun move(bar: SeekBar, progress: Int) {
        bar.progress = progress
        shadowOf(bar).onSeekBarChangeListener.onProgressChanged(bar, progress, true)
        settle()
    }

    private fun assertStaysUnderTheFinger(key: String) {
        bring(key)
        val bar = bar(key)
        val before = place(bar)
        shadowOf(bar).onSeekBarChangeListener.onStartTrackingTouch(bar)
        for (progress in listOf(SliderScale.MAX, 0, SliderScale.MIDDLE, SliderScale.MAX)) {
            move(bar, progress)
            assertEquals("$key at $progress", before, place(bar))
        }
        shadowOf(bar).onSeekBarChangeListener.onStopTrackingTouch(bar)
        settle()
        assertEquals("$key lifted", before, place(bar))
        shadowOf(bar).onSeekBarChangeListener.onStartTrackingTouch(bar)
        move(bar, 0)
        shadowOf(bar).onSeekBarChangeListener.onStopTrackingTouch(bar)
        settle()
        assertEquals("$key lifted low", before, place(bar))
    }

    @Test
    fun theKeyboardHeightSliderStaysUnderTheFinger() {
        open()
        assertStaysUnderTheFinger(HEIGHT)
    }

    @Test
    fun theOtherSlidersThatResizeThePreviewStayToo() {
        open()
        for (key in listOf("android.candidate_bar_height", "appearance.font_size")) assertStaysUnderTheFinger(key)
    }

    @Test
    fun aSettingOpenedFromTheSearchStandsBelowThePreview() {
        for (key in listOf("appearance.tsf_preedit_style", "android.key_radius")) {
            val intent = Intent(application, SettingsActivity::class.java)
                .putExtra(SettingsActivity.EXTRA_DESIGN_PAGE, "appearance")
                .putExtra(SettingsActivity.EXTRA_ANCHOR, key)
            screen = Robolectric.buildActivity(SettingsActivity::class.java, intent).setup().visible().get()
            settle()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
            screen.findViewById<ScrollView>(R.id.settings_scroll).computeScroll()
            settle()
            val preview = screen.findViewById<View>(R.id.settings_preview)
            val lowest = place(preview)[1] + preview.height
            val gap = (place(row(key))[1] - lowest) / screen.resources.displayMetrics.density
            assertTrue("$key $gap", gap in 0f..40f)
        }
    }

    @Test
    fun aRowKeepsItsHeightWhenItsResetButtonAppears() {
        open()
        val before = row(HEIGHT).height
        dragTo(HEIGHT, SliderScale.MAX)
        assertEquals(before, row(HEIGHT).height)
    }

    @Test
    fun switchingThePreeditRowDoesNotResizeThePreview() {
        open()
        val before = screen.findViewById<View>(R.id.settings_preview).height
        stored.edit().putString("appearance.candidate_window_preedit_style", "empty").commit()
        screen.javaClass.getDeclaredMethod("onResume").apply { isAccessible = true }.invoke(screen)
        settle()
        assertEquals(before, screen.findViewById<View>(R.id.settings_preview).height)
    }

    @Test
    fun thePreviewStillShowsATallerKeyboard() {
        open()
        val bar = bar(HEIGHT)
        fun shownHeight(progress: Int): Float {
            shadowOf(bar).onSeekBarChangeListener.onStartTrackingTouch(bar)
            move(bar, progress)
            shadowOf(bar).onSeekBarChangeListener.onStopTrackingTouch(bar)
            settle()
            val preview = screen.findViewById<ViewGroup>(R.id.settings_preview)
            val keyboard = descendants(preview).filterIsInstance<KeyboardView>().single()
            return keyboard.height * preview.getChildAt(0).scaleY
        }
        val short = shownHeight(0)
        val usual = shownHeight(SliderScale.MIDDLE)
        val tall = shownHeight(SliderScale.MAX)
        assertTrue("$short $usual $tall", short < usual && usual < tall)
    }

    private fun previewScale() = screen.findViewById<ViewGroup>(R.id.settings_preview).getChildAt(0).scaleX

    private fun dragTo(key: String, progress: Int) {
        val bar = bar(key)
        shadowOf(bar).onSeekBarChangeListener.onStartTrackingTouch(bar)
        move(bar, progress)
        shadowOf(bar).onSeekBarChangeListener.onStopTrackingTouch(bar)
        settle()
    }

    private fun shownKeyboardPixels(): Int {
        val preview = screen.findViewById<ViewGroup>(R.id.settings_preview)
        return descendants(preview).filterIsInstance<KeyboardView>().single().height
    }

    @Test
    fun theTallestKeyboardTheSliderGivesIsAboutThreeTenthsOverTheUsualOne() {
        open()
        val usual = shownKeyboardPixels()
        dragTo(HEIGHT, SliderScale.MAX)
        val ratio = shownKeyboardPixels().toFloat() / usual
        assertTrue("$ratio", ratio > 1.2f && ratio < 1.4f)
    }

    private fun assertWholeKeyboardIsInsideTheCard(position: String) {
        val card = screen.findViewById<ViewGroup>(R.id.settings_preview)
        val keyboard = card.getChildAt(0)
        assertEquals(position, keyboard.scaleX, keyboard.scaleY, 0f)
        assertTrue("$position ${keyboard.scaleX}", keyboard.scaleX > 0.5f && keyboard.scaleX < 1f)
        assertTrue(position, keyboard.translationX > 0f && keyboard.translationY > 0f)
        assertTrue(position, keyboard.translationX + keyboard.width * keyboard.scaleX < card.width)
    }

    @Test
    fun everySliderPositionKeepsTheWholeKeyboardInsideThePreviewCard() {
        open()
        for (key in listOf(HEIGHT, "android.candidate_bar_height", "appearance.font_size")) {
            for (progress in listOf(0, SliderScale.MIDDLE, SliderScale.MAX)) {
                dragTo(key, progress)
                assertWholeKeyboardIsInsideTheCard("$key at $progress")
            }
        }
    }

    @Test
    fun aTallerKeyboardThanTheSliderGivesIsKeptAndShownSmaller() {
        stored.edit().putInt("keyboard_height_percent", 60).commit()
        open()
        assertEquals(SliderScale.MAX, bar(HEIGHT).progress)
        assertTrue("${previewScale()}", previewScale() < 1f)
        val screenHeight = screen.resources.displayMetrics.heightPixels
        assertEquals(screenHeight * 0.6f, shownKeyboardPixels().toFloat(), 1f)
        assertEquals(60, stored.getInt("keyboard_height_percent", -1))
    }

    private companion object {
        const val HEIGHT = "android.keyboard_height_percent"
    }
}
