/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.app.Activity
import android.content.res.Configuration
import android.graphics.Color
import android.inputmethodservice.InputMethodService.Insets
import android.os.Looper
import android.util.TypedValue
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.widget.FrameLayout
import app.msime.android.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

private const val WIDTH = 1080
private const val SCREEN = 2400

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-420dpi")
class TallInputWindowTest {
    private val harness = ServiceHarness()
    private val window = harness.service.window.window!!
    private val area: View get() = window.findViewById(android.R.id.inputArea)

    private fun assertFillsTheScreen() {
        assertEquals(MATCH_PARENT, window.attributes.height)
        assertEquals(MATCH_PARENT, area.layoutParams.height)
        val keyboard = harness.rootView.layoutParams as FrameLayout.LayoutParams
        assertEquals(WRAP_CONTENT, keyboard.height)
        assertEquals(Gravity.BOTTOM, keyboard.gravity)
    }

    private fun layOutTheWindow() {
        val decor = window.decorView
        area.visibility = View.VISIBLE
        val host = Robolectric.buildActivity(Activity::class.java).setup().get()
        host.windowManager.addView(decor, WindowManager.LayoutParams(WIDTH, SCREEN))
        shadowOf(Looper.getMainLooper()).idle()
        relayOutTheWindow()
    }

    private fun relayOutTheWindow() {
        val decor = window.decorView
        decor.measure(
            MeasureSpec.makeMeasureSpec(WIDTH, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(SCREEN, MeasureSpec.EXACTLY)
        )
        decor.layout(0, 0, WIDTH, SCREEN)
    }

    private fun showForTyping() {
        harness.service.setInputView(harness.rootView)
        harness.service.onStartInputView(harness.service.currentInputEditorInfo, false)
    }

    @Test
    fun theWindowIsAlreadyFullScreenBeforeItIsFirstShown() {
        window.setLayout(MATCH_PARENT, WRAP_CONTENT)

        harness.service.setInputView(harness.rootView)

        assertFillsTheScreen()
    }

    @Test
    fun hidingAndShowingAgainDoesNotShrinkTheWindow() {
        showForTyping()

        harness.service.onConfigureWindow(window, false, false)

        assertFillsTheScreen()
    }

    @Test
    fun aTurnedScreenDoesNotShrinkTheWindowForTheNextShow() {
        showForTyping()
        RuntimeEnvironment.setQualifiers("+land")
        harness.service.onConfigurationChanged(Configuration(application.resources.configuration))
        harness.service.onConfigureWindow(window, false, false)

        assertEquals(MATCH_PARENT, window.attributes.height)
    }

    @Test
    fun theWindowFillsTheScreenWhenTypingStarts() {
        showForTyping()

        assertFillsTheScreen()
    }

    @Test
    fun theAppIsToldWhereTheKeyboardStartsNotWhereTheWindowStarts() {
        showForTyping()
        layOutTheWindow()
        val at = IntArray(2)
        harness.rootView.getLocationInWindow(at)

        val insets = Insets()
        harness.service.onComputeInsets(insets)

        assertTrue(at[1] > SCREEN / 3)
        assertEquals(SCREEN, at[1] + harness.rootView.height)
        assertEquals(at[1], insets.contentTopInsets)
        assertEquals(at[1], insets.visibleTopInsets)
        assertEquals(Insets.TOUCHABLE_INSETS_CONTENT, insets.touchableInsets)
    }

    @Test
    fun spellingNeitherRaisesTheKeyboardNorCoversTheApp() {
        showForTyping()
        layOutTheWindow()
        val idle = harness.rootView.height

        harness.type("ni")
        shadowOf(Looper.getMainLooper()).idle()
        relayOutTheWindow()
        val at = IntArray(2)
        harness.rootView.getLocationInWindow(at)
        val insets = Insets()
        harness.service.onComputeInsets(insets)

        assertEquals(View.VISIBLE, harness.preeditChip.visibility)
        assertEquals(idle, harness.rootView.height)
        assertEquals(at[1], insets.contentTopInsets)
        assertEquals(Insets.TOUCHABLE_INSETS_CONTENT, insets.touchableInsets)
    }

    @Test
    fun theKeyboardWindowPaintsNoStatusBar() {
        val themed = ContextThemeWrapper(application, R.style.Theme_Msime_Ime)
        val value = TypedValue()
        assertTrue(themed.theme.resolveAttribute(android.R.attr.statusBarColor, value, true))

        assertEquals(Color.TRANSPARENT, value.data)
    }
}
