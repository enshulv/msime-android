/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import android.graphics.RectF
import android.view.View
import app.msime.android.R
import app.msime.android.theme.ThemeManager
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-420dpi")
class KeyboardHeightTest {
    private val context = RuntimeEnvironment.getApplication().also { it.setTheme(R.style.Theme_Msime) }

    private fun measured(layout: KeyboardLayout): KeyboardView {
        val view = KeyboardView(context)
        view.setLayout(layout)
        view.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
        return view
    }

    private fun KeyboardView.rowHeight(): Float {
        val field = KeyboardView::class.java.getDeclaredField("keyRects").also { it.isAccessible = true }
        return (((field.get(this) as List<*>).first() as List<*>).first() as RectF).height()
    }

    @Test
    fun nineKeyRowsAreAsTallAsQwertyRows() =
        assertEquals(measured(KeyboardLayout.QWERTY).rowHeight(), measured(KeyboardLayout.NINE_KEY).rowHeight(), 1f)

    @Test
    fun nineKeyIsOneRowAndGapTallerThanQwerty() {
        val density = context.resources.displayMetrics.density
        val extra = measured(KeyboardLayout.NINE_KEY).measuredHeight - measured(KeyboardLayout.QWERTY).measuredHeight
        assertEquals(54 * density, extra.toFloat(), 1f)
    }

    @Test
    fun zhuyinRowsAreAsTallAsQwertyRows() =
        assertEquals(measured(KeyboardLayout.QWERTY).rowHeight(), measured(KeyboardLayout.ZHUYIN).rowHeight(), 1f)

    @Test
    fun theFourteenAndEighteenKeyRowsAreAsTallAsQwertyRows() {
        val qwerty = measured(KeyboardLayout.QWERTY).rowHeight()
        assertEquals(qwerty, measured(KeyboardLayout.FOURTEEN_KEY).rowHeight(), 1f)
        assertEquals(qwerty, measured(KeyboardLayout.EIGHTEEN_KEY).rowHeight(), 1f)
    }

    @Test
    fun theFieldKeypadsAreAsTallAsQwerty() {
        val qwerty = measured(KeyboardLayout.QWERTY).measuredHeight
        listOf(KeyboardLayout.FIELD_NUMBER, KeyboardLayout.FIELD_PHONE, KeyboardLayout.FIELD_DATETIME).forEach {
            assertEquals(qwerty, measured(it).measuredHeight)
        }
    }

    @Test
    fun aChosenKeyboardHeightAppliesToEveryOne() {
        ThemeManager.setKeyboardHeightPercent(context, 40)
        val qwerty = measured(KeyboardLayout.QWERTY).measuredHeight
        listOf(
            KeyboardLayout.NINE_KEY,
            KeyboardLayout.ZHUYIN,
            KeyboardLayout.FIELD_NUMBER,
            KeyboardLayout.FIELD_PHONE
        ).forEach {
            assertEquals(qwerty, measured(it).measuredHeight)
        }
    }
}
