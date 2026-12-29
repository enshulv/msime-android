/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import android.graphics.RectF
import android.view.View
import app.msime.android.R
import app.msime.android.settings.SettingCatalog
import app.msime.android.settings.SettingControl
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.ui.SettingSliders
import app.msime.android.settings.ui.SliderScale
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-420dpi")
class KeycapShareTest {
    private val context = RuntimeEnvironment.getApplication().also { it.setTheme(R.style.Theme_Msime) }

    private class Key(val cell: RectF, val cap: RectF) {
        val widthShare get() = cap.width() / cell.width()
        val heightShare get() = cap.height() / cell.height()
    }

    private fun sliderEnd(key: String, progress: Int): Int {
        val entry = SettingCatalog.entries.first { it.key == key }
        val control = entry.control as SettingControl.Range
        return SettingSliders.scale(entry, control) { 0 }.valueAt(progress).toInt()
    }

    private fun widest() = sliderEnd(SettingKeys.AndroidKeyHMargin.KEY, SliderScale.MAX) to
        sliderEnd(SettingKeys.AndroidKeyVMargin.KEY, SliderScale.MAX)

    private fun narrowest() = sliderEnd(SettingKeys.AndroidKeyHMargin.KEY, 0) to
        sliderEnd(SettingKeys.AndroidKeyVMargin.KEY, 0)

    private fun keys(margins: Pair<Int, Int>, layout: KeyboardLayout): List<List<Key>> {
        SettingsStore(context).setInt("key_h_margin", margins.first)
        SettingsStore(context).setInt("key_v_margin", margins.second)
        val view = KeyboardView(context)
        view.setLayout(layout)
        view.measure(
            View.MeasureSpec.makeMeasureSpec(context.resources.displayMetrics.widthPixels, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
        val cells = KeyboardView::class.java.getDeclaredField("keyRects").also { it.isAccessible = true }
        val appearance = KeyboardView::class.java
            .getDeclaredMethod("appearanceRect", RectF::class.java, RectF::class.java)
            .also { it.isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        return (cells.get(view) as List<List<RectF>>).map { row ->
            row.map { Key(RectF(it), RectF(appearance.invoke(view, it, RectF()) as RectF)) }
        }
    }

    private fun assertEveryCapKeeps(share: Float, margins: Pair<Int, Int>) {
        for ((name, layout) in LAYOUTS) {
            for (key in keys(margins, layout).flatten()) {
                assertTrue("$name width ${key.widthShare}", key.widthShare >= share - SLACK)
                assertTrue("$name height ${key.heightShare}", key.heightShare >= share - SLACK)
            }
        }
    }

    @Test
    fun atTheRightEndOfTheSlidersAPortraitLetterCapKeepsSevenTenthsOfItsCell() {
        for (key in keys(widest(), KeyboardLayout.QWERTY).flatten()) {
            assertTrue("width ${key.widthShare}", key.widthShare >= 0.7f - SLACK)
            assertTrue("height ${key.heightShare}", key.heightShare >= 0.7f - SLACK)
        }
    }

    @Test
    fun theRightEndIsPlainlyRoomierThanTheDefault() {
        val usual = keys(0 to 0, KeyboardLayout.QWERTY)[0][0]
        val wide = keys(widest(), KeyboardLayout.QWERTY)[0][0]
        assertTrue(wide.cap.width() < usual.cap.width() * 0.8f)
        assertTrue(wide.cap.height() < usual.cap.height() * 0.8f)
    }

    @Test
    fun atTheRightEndEveryLayoutStillDrawsKeys() = assertEveryCapKeeps(0.6f, widest())

    @Test
    @Config(qualifiers = "zh-rCN-w320dp-h640dp-420dpi")
    fun atTheRightEndANarrowScreenKeepsSevenTenthsToo() = assertEveryCapKeeps(0.7f, widest())

    @Test
    @Config(qualifiers = "zh-rCN-w891dp-h411dp-land-420dpi")
    fun atTheRightEndASidewaysScreenKeepsSevenTenthsToo() = assertEveryCapKeeps(0.7f, widest())

    @Test
    fun aStoredValuePastTheSliderStillDrawsKeys() = assertEveryCapKeeps(0.6f, STORED_LARGEST)

    @Test
    @Config(qualifiers = "zh-rCN-w320dp-h640dp-420dpi")
    fun aStoredValuePastTheSliderStillDrawsKeysOnANarrowScreen() = assertEveryCapKeeps(0.6f, STORED_LARGEST)

    @Test
    @Config(qualifiers = "zh-rCN-w891dp-h411dp-land-420dpi")
    fun aStoredValuePastTheSliderStillDrawsKeysSideways() = assertEveryCapKeeps(0.6f, STORED_LARGEST)

    @Test
    fun theLeftEndNeverPressesOneCapOntoAnother() {
        for ((name, layout) in LAYOUTS) {
            val caps = keys(narrowest(), layout).flatten().map { it.cap }
            for ((index, cap) in caps.withIndex()) {
                for (other in caps.drop(index + 1)) assertTrue(name, !RectF.intersects(cap, other))
            }
        }
    }

    private companion object {
        const val SLACK = 0.001f
        val STORED_LARGEST = 12 to 12
        val LAYOUTS = listOf("26" to KeyboardLayout.QWERTY, "9" to KeyboardLayout.NINE_KEY)
    }
}
