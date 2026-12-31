/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.view.View
import app.msime.android.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val WIDTH = 411

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-mdpi")
class FloatingSpellingTest {
    private lateinit var harness: ServiceHarness

    @Before
    fun setUp() {
        harness = ServiceHarness()
        layOut()
    }

    private fun view(id: Int): View = harness.rootView.findViewById(id)

    private fun layOut(width: Int = WIDTH) {
        val root = harness.rootView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        root.layout(0, 0, width, root.measuredHeight)
    }

    private fun type(text: String) {
        harness.type(text)
        layOut()
    }

    private fun place(view: View): Pair<Int, Int> = generateSequence(view) { it.parent as? View }
        .takeWhile { it !== harness.rootView }
        .fold(0 to 0) { (left, top), next -> left + next.left to top + next.top }

    private fun screenLeft(view: View): Int = place(view).first

    private fun screenTop(view: View): Int = place(view).second

    @Test
    fun theLabelIsOnlyAsWideAsItsTextAndSitsOnTheUpperLeftEdge() {
        type("ni")
        val chip = view(R.id.preedit_chip)
        val short = chip.width

        assertTrue("$short", short in 1 until WIDTH / 4)
        assertEquals(0, screenLeft(chip))
        assertEquals(screenTop(view(R.id.one_handed_frame)), screenTop(chip) + chip.height)

        type("hao")
        assertTrue(chip.width > short)
    }

    @Test
    fun aLongSpellingLeavesTheRightEdgeFree() {
        type("nihao".repeat(12))

        assertTrue(view(R.id.preedit_chip).width <= WIDTH * 0.92f)
    }

    @Test
    fun theTopRowIsFiftyTwoWhetherIdleOrTypingAndTheKeyboardDoesNotMove() {
        val frame = view(R.id.one_handed_frame)
        val idle = screenTop(frame) to frame.height
        assertEquals(52, view(R.id.top_strip).height)

        type("ni")

        assertEquals(52, view(R.id.top_strip).height)
        assertEquals(idle, screenTop(frame) to frame.height)
    }

    @Test
    fun inOneHandedModeTheLabelStandsOverTheKeyColumn() {
        settingsPreferences().edit().putString("android.one_handed", "right").commit()
        harness = ServiceHarness()
        layOut()
        type("ni")

        assertEquals(screenLeft(view(R.id.panel_root)), screenLeft(view(R.id.preedit_chip)))
        assertTrue(screenLeft(view(R.id.preedit_chip)) > 0)
    }

    @Test
    fun hidingTheSpellingLeavesTheKeyboardWhereItWas() {
        val frame = view(R.id.one_handed_frame)
        val top = screenTop(frame)
        settingsPreferences().edit().putString("appearance.candidate_window_preedit_style", "empty").commit()
        harness.service.onStartInputView(harness.service.currentInputEditorInfo, false)
        type("ni")

        assertEquals(View.GONE, view(R.id.preedit_chip).visibility)
        assertEquals(top, screenTop(frame))
    }
}
