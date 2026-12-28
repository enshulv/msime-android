/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import android.graphics.RectF
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import app.msime.android.R
import app.msime.android.panels.PopupLayer
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-mdpi")
class KeyPreviewTest {
    private val context = RuntimeEnvironment.getApplication().also { it.setTheme(R.style.Theme_Msime) }
    private val root = LayoutInflater.from(context).inflate(R.layout.ime_input, null) as FrameLayout
    private val overlay = root.findViewById<PopupLayer>(R.id.popup_overlay)

    private fun preview(key: RectF): FrameLayout.LayoutParams {
        root.measure(
            View.MeasureSpec.makeMeasureSpec(411, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(891, View.MeasureSpec.AT_MOST)
        )
        root.layout(0, 0, root.measuredWidth, root.measuredHeight)
        KeyPopup(overlay).showPreview(key, "q", "1")
        return overlay.getChildAt(overlay.childCount - 1).layoutParams as FrameLayout.LayoutParams
    }

    @Test
    fun thePreviewIsLargerThanItsKeyAndWhollyAboveIt() {
        for (key in listOf(RectF(5f, 56f, 40f, 100f), RectF(370f, 180f, 406f, 224f))) {
            val shown = preview(key)

            assertTrue(shown.width > key.width() + 10)
            assertTrue(shown.height > key.height())
            assertTrue(shown.topMargin >= 0 && shown.leftMargin >= 0)
            assertTrue(shown.leftMargin + shown.width <= 411)
            assertTrue(shown.topMargin + shown.height <= key.top)
        }
    }
}
