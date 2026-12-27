/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import android.graphics.RectF
import android.view.View
import app.msime.android.R
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w891dp-h411dp-land-420dpi")
class LandscapeKeyboardTest {
    private val context = RuntimeEnvironment.getApplication().also { it.setTheme(R.style.Theme_Msime) }
    private val screen = context.resources.displayMetrics.heightPixels

    private fun assertFits(layout: KeyboardLayout, share: Float) {
        val view = KeyboardView(context)
        view.setLayout(layout)
        view.measure(
            View.MeasureSpec.makeMeasureSpec(2146, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
        val field = KeyboardView::class.java.getDeclaredField("keyRects").also { it.isAccessible = true }
        val keys = (field.get(view) as List<*>).flatMap { row -> (row as List<*>).map { it as RectF } }
        assertTrue("height ${view.measuredHeight} of screen $screen", view.measuredHeight <= screen * share)
        for (key in keys) {
            assertTrue("$key leaves the view", key.left >= 0f && key.right <= view.width && key.bottom <= view.height)
        }
    }

    @Test
    fun theLetterKeyboardLeavesRoomForTheAppInLandscape() = assertFits(KeyboardLayout.QWERTY, 0.46f)

    @Test
    fun theNineKeyKeyboardLeavesRoomForTheAppInLandscape() = assertFits(KeyboardLayout.NINE_KEY, 0.56f)

    @Test
    fun theZhuyinKeyboardLeavesRoomForTheAppInLandscape() = assertFits(KeyboardLayout.ZHUYIN, 0.56f)
}
