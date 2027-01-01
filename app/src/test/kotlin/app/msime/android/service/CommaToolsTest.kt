/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.graphics.RectF
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import app.msime.android.keyboard.KeyAction
import app.msime.android.keyboard.KeyboardLayout
import app.msime.android.keyboard.KeyboardLayouts
import app.msime.android.keyboard.KeyboardView
import app.msime.android.keyboard.OneHanded
import app.msime.android.panels.PanelTab
import app.msime.android.settings.SettingsActivity
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.ToolbarSettings
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

private const val CELL = 48f

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h800dp-mdpi")
class CommaToolsTest {
    private val application = RuntimeEnvironment.getApplication()
    private val harness = ServiceHarness()
    private val view: KeyboardView = harness.keyboardView

    private fun read(name: String) =
        KeyboardView::class.java.getDeclaredField(name).also { it.isAccessible = true }.get(view) as List<*>

    private fun comma(): RectF {
        view.measure(
            View.MeasureSpec.makeMeasureSpec(411, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
        val keys = read("rows").flatMap { it as List<*> }.map { (it as KeyboardLayouts.Key).action }
        return read("keyRects").flatMap { it as List<*> }[keys.indexOf(KeyAction.Punctuation(','))] as RectF
    }

    private fun send(action: Int, x: Float, y: Float) {
        val event = MotionEvent.obtain(0, 0, action, x, y, 0)
        view.onTouchEvent(event)
        event.recycle()
    }

    private fun hold(across: Float = 0f, up: Float = 0f) {
        val key = comma()
        send(MotionEvent.ACTION_DOWN, key.centerX(), key.centerY())
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(600))
        assertTrue(harness.keyPopup.isAltShowing)
        send(MotionEvent.ACTION_MOVE, key.centerX() + across, key.centerY() - up)
        send(MotionEvent.ACTION_UP, key.centerX() + across, key.centerY() - up)
        assertFalse(harness.keyPopup.isAltShowing)
        assertEquals(emptyList<String>(), harness.committed)
    }

    private fun handed() = OneHanded.of(ToolbarSettings(SettingsStore(application)).oneHanded())

    private fun started() = shadowOf(application).nextStartedActivity?.component?.className

    private fun openTab(): PanelTab? {
        if ((harness.unified.view.parent as? View)?.visibility != View.VISIBLE) return null
        return ReflectionHelpers.getField(harness.unified, "tab")
    }

    @Test
    fun lettingGoWithoutMovingOpensTheEmojiPanel() {
        hold()

        assertEquals(PanelTab.EMOJI, openTab())
        assertEquals(OneHanded.OFF, handed())
        assertNull(started())
    }

    @Test
    fun theOneOnTheLeftTurnsOneHandedModeOnAndOffAgain() {
        hold(across = -CELL)
        assertTrue(handed() != OneHanded.OFF)
        assertNull(openTab())

        hold(across = -CELL)
        assertEquals(OneHanded.OFF, handed())
    }

    @Test
    fun theOneOnTheRightOpensTheSettings() {
        hold(across = CELL)

        assertEquals(SettingsActivity::class.java.name, started())
        assertNull(openTab())
    }

    @Test
    fun slidingFarAwayChoosesNothing() {
        hold(across = 300f)

        assertNull(openTab())
        assertNull(started())
        assertEquals(OneHanded.OFF, handed())
    }

    @Test
    fun theZhuyinCommaOffersTheSameThree() {
        view.setLayout(KeyboardLayout.ZHUYIN)
        hold(across = CELL)

        assertEquals(SettingsActivity::class.java.name, started())
    }
}
