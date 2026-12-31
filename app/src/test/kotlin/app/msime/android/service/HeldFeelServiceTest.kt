/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.graphics.RectF
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import app.msime.android.data.GlyphFilter
import app.msime.android.engine.enterMode
import app.msime.android.keyboard.KeyAction
import app.msime.android.keyboard.KeyboardLayouts
import app.msime.android.keyboard.KeyboardView
import app.msime.android.settings.SettingKeys
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

private const val LONG_ENOUGH = 3000L
private const val PAST_THE_DELAY = 600L

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-420dpi")
class HeldFeelServiceTest {
    @Before
    fun drawEveryGlyph() {
        GlyphFilter.glyphs = { true }
    }

    @After
    fun askTheDeviceAgain() {
        GlyphFilter.glyphs = GlyphFilter.deviceGlyphs
    }

    private fun ServiceHarness.hold(wanted: KeyAction, millis: Long) {
        val view = keyboardView
        view.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
        val cells = KeyboardView::class.java.getDeclaredField("keyRects").also { it.isAccessible = true }.get(view)
        val rows = view.shownRows
        val row = rows.indexOfFirst { keys -> keys.any { it.action == wanted } }
        val column = rows[row].indexOfFirst { it.action == wanted }
        val rect = ((cells as List<*>)[row] as List<*>)[column] as RectF
        fun send(action: Int) {
            val event = MotionEvent.obtain(0L, 0L, action, rect.centerX(), rect.centerY(), 0)
            view.dispatchTouchEvent(event)
            event.recycle()
        }
        send(MotionEvent.ACTION_DOWN)
        shadowOf(Looper.getMainLooper()).idleFor(millis, TimeUnit.MILLISECONDS)
        send(MotionEvent.ACTION_UP)
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun ServiceHarness.writeAWord() {
        type("nihao")
        press(KeyAction.Space)
    }

    @Test
    fun holdingDeleteOnASpellingWaitsForTheFingerToSlide() {
        val harness = ServiceHarness()
        harness.writeAWord()
        val written = harness.screen
        harness.type("zhongguo")

        harness.hold(KeyAction.Delete, LONG_ENOUGH)

        assertEquals("zhongguo", harness.engine.raw())
        assertEquals(written + "zhong'guo", harness.screen)
    }

    @Test
    fun holdingDeleteInAQuickModeStopsWhenWhatWasTypedIsGone() {
        val harness = ServiceHarness()
        harness.writeAWord()
        val written = harness.screen
        assertTrue(harness.engine.enterMode('V'))
        harness.type("12")
        assertNotEquals("", harness.engine.raw())

        harness.hold(KeyAction.Delete, LONG_ENOUGH)

        assertEquals("", harness.engine.raw())
        assertEquals(written, harness.screen)

        harness.hold(KeyAction.Delete, LONG_ENOUGH)

        assertNotEquals(written, harness.screen)
    }

    @Test
    fun holdingDeleteWithNothingSpelledKeepsDeleting() {
        val harness = ServiceHarness()
        harness.writeAWord()
        harness.writeAWord()

        harness.hold(KeyAction.Delete, LONG_ENOUGH)

        assertEquals("", harness.screen)
    }

    @Test
    fun swipingLeftOnDeleteClearsTheSpellingAndOtherwiseDoesNothing() {
        val harness = ServiceHarness()
        harness.writeAWord()
        val written = harness.screen
        harness.type("zhongguo")

        harness.press(KeyAction.Delete, KeyboardLayouts.ACTION_SWIPE_LEFT)

        assertEquals("", harness.engine.raw())
        assertEquals(written, harness.screen)

        harness.press(KeyAction.Delete, KeyboardLayouts.ACTION_SWIPE_LEFT)

        assertEquals(written, harness.screen)
    }

    @Test
    fun aHeldLetterTypesWhatIsPrintedOnItsKey() {
        val harness = ServiceHarness()

        "qes".forEach { harness.hold(KeyAction.Letter(it), PAST_THE_DELAY) }

        assertEquals("13#", harness.committed.joinToString(""))
    }

    @Test
    fun aHeldLetterTypesWhatIsPrintedOnItsKeyInEnglishToo() {
        val harness = ServiceHarness()
        harness.press(KeyAction.Language)

        "pa".forEach { harness.hold(KeyAction.Letter(it), PAST_THE_DELAY) }

        assertEquals("0@", harness.committed.joinToString(""))
    }

    @Test
    fun aHeldNineKeyTypesItsDigit() {
        settingsPreferences().edit().clear().putInt(SettingKeys.AndroidKeyboardType.STORAGE, 1).commit()
        val harness = ServiceHarness()

        harness.hold(KeyAction.Digit('7'), PAST_THE_DELAY)

        assertEquals(listOf("7"), harness.committed)
    }
}
