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
import app.msime.android.theme.ThemeManager
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val NAVIGATION_BAR = 126
private const val PORTRAIT_SCREEN = 2274
private const val PORTRAIT_NINE_KEY_WINDOW = 1037
private const val LANDSCAPE_NINE_KEY_WINDOW = 730
private const val WHOLE_LANDSCAPE_WIDTH = 2400
private const val LANDSCAPE_WINDOW = 1080
private const val LANDSCAPE_WIDTH = 2272
private const val APP_OWN_HEIGHT = 133
private const val PANEL_HEIGHT = 788

private fun nineKeyInput(): View {
    val root = ServiceHarness().service.onCreateInputView()
    root.findViewById<KeyboardView>(R.id.keyboard_view).setLayout(KeyboardLayout.NINE_KEY)
    return root
}

private fun View.openPanel(height: Int): FrameLayout {
    findViewById<View>(R.id.keyboard_view).visibility = View.GONE
    val container = findViewById<FrameLayout>(R.id.panel_container)
    container.visibility = View.VISIBLE
    container.layoutParams = container.layoutParams.apply { this.height = height }
    return container
}

private fun View.measuredWithin(width: Int, mode: Int, limit: Int): Int {
    measure(
        View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(limit, mode)
    )
    layout(0, 0, measuredWidth, measuredHeight)
    return measuredHeight
}

private fun View.windowHeight(width: Int, screen: Int): Int {
    val asked = measuredWithin(width, View.MeasureSpec.AT_MOST, screen)
    return measuredWithin(width, View.MeasureSpec.AT_MOST, asked)
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h914dp-port-420dpi")
class PortraitResourcesInALandscapeWindowTest {
    private fun rotated(): View = nineKeyInput().apply { setPadding(0, 0, 0, NAVIGATION_BAR) }

    private fun assertEditorKeepsHeight(root: View) {
        val height = root.windowHeight(LANDSCAPE_WIDTH, LANDSCAPE_WINDOW)
        assertTrue("$height of $LANDSCAPE_WINDOW", height < LANDSCAPE_WINDOW - APP_OWN_HEIGHT)
    }

    private fun shareOfTurnedScreen(root: View, share: Float): Int =
        (root.resources.displayMetrics.widthPixels * share).roundToInt()

    @Test
    fun theNineKeyKeyboardTakesItsLandscapeHeight() {
        val root = rotated()
        assertEditorKeepsHeight(root)
        assertEquals(shareOfTurnedScreen(root, 0.55f), root.findViewById<View>(R.id.keyboard_view).height)
    }

    @Test
    fun theOneHandedKeyboardTakesItsLandscapeHeight() {
        val root = rotated()
        root.findViewById<OneHandedFrame>(R.id.one_handed_frame).mode = OneHanded.LEFT
        assertEditorKeepsHeight(root)
        assertEquals(shareOfTurnedScreen(root, 0.55f), root.findViewById<View>(R.id.keyboard_view).height)
    }

    @Test
    fun aChosenKeyboardHeightIsTakenFromTheTurnedScreen() {
        ThemeManager.setKeyboardHeightPercent(application, 40)
        val root = rotated()
        assertEditorKeepsHeight(root)
        assertEquals(shareOfTurnedScreen(root, 0.40f), root.findViewById<View>(R.id.keyboard_view).height)
    }

    @Test
    fun anOpenPanelFitsTheLandscapeKeyArea() {
        val root = rotated()
        val container = root.openPanel(PANEL_HEIGHT)
        assertEditorKeepsHeight(root)
        assertEquals(shareOfTurnedScreen(root, 0.55f), container.height)
    }

    @Test
    fun theKeyboardKeepsItsHeightWhenAskedAgainWithinIt() {
        val root = rotated()
        val width = root.resources.displayMetrics.widthPixels
        val asked = root.measuredWithin(width, View.MeasureSpec.AT_MOST, PORTRAIT_SCREEN)
        assertEquals(PORTRAIT_NINE_KEY_WINDOW, asked)
        assertEquals(PORTRAIT_NINE_KEY_WINDOW, root.measuredWithin(width, View.MeasureSpec.AT_MOST, asked))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w866dp-h411dp-land-420dpi")
class LandscapeResourcesInALandscapeWindowTest {
    @Test
    fun theKeyboardKeepsItsHeightWhenAskedAgainWithinIt() {
        val root = nineKeyInput()
        val asked = root.measuredWithin(WHOLE_LANDSCAPE_WIDTH, View.MeasureSpec.AT_MOST, LANDSCAPE_WINDOW)
        assertEquals(LANDSCAPE_NINE_KEY_WINDOW, asked)
        assertEquals(LANDSCAPE_NINE_KEY_WINDOW, root.measuredWithin(LANDSCAPE_WIDTH, View.MeasureSpec.AT_MOST, asked))
    }

    @Test
    fun aPanelKeepsItsHeight() {
        val root = nineKeyInput()
        val container = root.openPanel(PANEL_HEIGHT)
        root.windowHeight(LANDSCAPE_WIDTH, 2000)
        assertEquals(PANEL_HEIGHT, container.height)
    }
}
