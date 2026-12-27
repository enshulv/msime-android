/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import app.msime.android.R
import app.msime.android.keyboard.KeyboardLayout
import app.msime.android.keyboard.KeyboardView
import app.msime.android.keyboard.OneHanded
import app.msime.android.keyboard.OneHandedFrame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val NAVIGATION_BAR = 126
private const val LANDSCAPE_WINDOW = 1017
private const val LANDSCAPE_WIDTH = 2272
private const val EDITOR_LINE = 126

private fun nineKeyInput(): View {
    val root = ServiceHarness().service.onCreateInputView()
    root.findViewById<KeyboardView>(R.id.keyboard_view).setLayout(KeyboardLayout.NINE_KEY)
    return root
}

private fun View.heightIn(width: Int, window: Int): Int {
    measure(
        View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(window, View.MeasureSpec.AT_MOST)
    )
    layout(0, 0, measuredWidth, measuredHeight)
    return measuredHeight
}

private fun View.naturalHeight(width: Int): Int {
    measure(
        View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
    )
    return measuredHeight
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h914dp-port-420dpi")
class PortraitMeasuredKeyboardInALandscapeWindowTest {
    private fun rotated(): View = nineKeyInput().apply { setPadding(0, 0, 0, NAVIGATION_BAR) }

    private fun assertLeavesALine(root: View) {
        val height = root.heightIn(LANDSCAPE_WIDTH, LANDSCAPE_WINDOW)
        assertTrue("$height of $LANDSCAPE_WINDOW", height <= LANDSCAPE_WINDOW - EDITOR_LINE)
    }

    @Test
    fun theNineKeyKeyboardLeavesALineForTheEditor() = assertLeavesALine(rotated())

    @Test
    fun theOneHandedKeyboardLeavesALineForTheEditor() {
        val root = rotated()
        root.findViewById<OneHandedFrame>(R.id.one_handed_frame).mode = OneHanded.LEFT
        assertLeavesALine(root)
    }

    @Test
    fun anOpenPanelLeavesALineAndFitsInsideTheKeyArea() {
        val root = rotated()
        root.findViewById<View>(R.id.keyboard_view).visibility = View.GONE
        val container = root.findViewById<FrameLayout>(R.id.panel_container)
        container.visibility = View.VISIBLE
        container.layoutParams = container.layoutParams.apply { height = 774 }
        assertLeavesALine(root)
        val area = container.parent as ViewGroup
        assertTrue("${container.height} of ${area.height}", container.height <= area.height)
    }

    @Test
    fun theSameKeyboardKeepsItsHeightInItsOwnWindow() {
        val root = rotated()
        val natural = root.naturalHeight(1080)
        assertEquals(natural, root.heightIn(1080, 2274))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w866dp-h411dp-land-420dpi")
class NineKeyInItsOwnLandscapeWindowTest {
    @Test
    fun theKeyboardIsNotSqueezed() {
        val root = nineKeyInput()
        val natural = root.naturalHeight(LANDSCAPE_WIDTH)
        assertEquals(natural, root.heightIn(LANDSCAPE_WIDTH, LANDSCAPE_WINDOW))
    }
}
