/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.app.Activity
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Rect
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
import app.msime.android.ime.WindowInsetsRules
import app.msime.android.panels.PopupLayer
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
    private val keyboard: View get() = harness.rootView.findViewById(R.id.one_handed_frame)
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
        keyboard.getLocationInWindow(at)

        val insets = Insets()
        harness.service.onComputeInsets(insets)

        assertTrue(at[1] > SCREEN / 3)
        assertEquals(SCREEN, at[1] + keyboard.height)
        assertEquals(at[1], insets.contentTopInsets)
        assertEquals(at[1], insets.visibleTopInsets)
        assertEquals(Insets.TOUCHABLE_INSETS_CONTENT, insets.touchableInsets)
    }

    @Test
    fun spellingNeitherRaisesTheKeyboardNorCoversTheApp() {
        showForTyping()
        layOutTheWindow()
        val idle = keyboard.height

        harness.type("ni")
        shadowOf(Looper.getMainLooper()).idle()
        relayOutTheWindow()
        val at = IntArray(2)
        keyboard.getLocationInWindow(at)
        val insets = Insets()
        harness.service.onComputeInsets(insets)

        assertEquals(View.VISIBLE, harness.preeditChip.visibility)
        assertEquals(idle, keyboard.height)
        assertEquals(at[1], insets.contentTopInsets)
        assertEquals(at[1], insets.visibleTopInsets)
    }

    @Test
    fun onlyTheLabelTakesTouchesAboveTheKeyboard() {
        showForTyping()
        layOutTheWindow()
        harness.type("ni")
        shadowOf(Looper.getMainLooper()).idle()
        relayOutTheWindow()
        val insets = Insets()
        harness.service.onComputeInsets(insets)
        val (keys, label) = WindowInsetsRules.touchableAreas(harness.rootView)

        assertEquals(Insets.TOUCHABLE_INSETS_REGION, insets.touchableInsets)
        assertEquals(Rect(0, insets.contentTopInsets, WIDTH, SCREEN), keys)
        assertEquals(keys.top, label.bottom)
        assertEquals(harness.preeditChip.width, label.width())
        assertTrue("$label", label.left == 0 && label.width() < WIDTH / 4)
    }

    @Test
    fun anOpenMenuTakesTouchesOverTheWholeInputView() {
        showForTyping()
        layOutTheWindow()
        val before = Insets().also(harness.service::onComputeInsets).contentTopInsets
        val popups: PopupLayer = harness.rootView.findViewById(R.id.popup_overlay)
        for (spelling in listOf("", "ni")) {
            harness.type(spelling)
            shadowOf(Looper.getMainLooper()).idle()
            popups.openMenu(View(application), 0, 0, 40)
            relayOutTheWindow()
            val insets = Insets()
            harness.service.onComputeInsets(insets)

            assertEquals(Insets.TOUCHABLE_INSETS_REGION, insets.touchableInsets)
            assertEquals(before, insets.contentTopInsets)
            assertTrue(
                WindowInsetsRules.touchableAreas(harness.rootView).any {
                    it.height() == harness.rootView.height
                }
            )
            popups.closeMenu()
        }
    }

    @Test
    fun theKeyboardWindowPaintsNoStatusBar() {
        val themed = ContextThemeWrapper(application, R.style.Theme_Msime_Ime)
        val value = TypedValue()
        assertTrue(themed.theme.resolveAttribute(android.R.attr.statusBarColor, value, true))

        assertEquals(Color.TRANSPARENT, value.data)
    }
}
