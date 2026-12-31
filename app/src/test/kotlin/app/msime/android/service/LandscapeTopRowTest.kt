/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.view.View
import app.msime.android.R
import app.msime.android.editor.Editors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w914dp-h411dp-land-420dpi")
class LandscapeTopRowTest {
    private val harness = ServiceHarness(editor = Editors.direct(""))

    private fun view(id: Int): View = harness.rootView.findViewById(id)

    private fun layOut() {
        val root = harness.rootView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        root.layout(0, 0, 2400, root.measuredHeight)
    }

    private val window: Int get() = view(R.id.top_strip).height + harness.keyboardView.height

    private val tallest = (411 * 2.625f * 0.62f).toInt() - 100

    @Test
    fun theTopRowStaysOneRowWhileSpelling() {
        layOut()
        val idle = window
        assertEquals(116f, view(R.id.top_strip).height.toFloat(), 1f)

        harness.type("nihao")
        layOut()

        assertEquals(idle, window)
        val spelling = view(R.id.preedit_chip)
        assertTrue("${spelling.width}", spelling.visibility == View.VISIBLE && spelling.width in 1 until 600)
        assertEquals(2400, view(R.id.top_strip).width)
    }

    @Test
    fun theKeyboardLeavesMoreThanAThirdOfTheScreen() {
        layOut()

        assertTrue("$window of $tallest", window <= tallest)
    }
}
