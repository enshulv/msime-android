/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h800dp-mdpi")
class CandidateLongPressServiceTest {
    private fun ServiceHarness.layOut() = rootView.run {
        measure(
            View.MeasureSpec.makeMeasureSpec(411, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.AT_MOST)
        )
        layout(0, 0, measuredWidth, measuredHeight)
    }

    private fun View.all(): List<View> {
        val group = this as? ViewGroup ?: return listOf(this)
        return listOf(this) + (0 until group.childCount).flatMap { group.getChildAt(it).all() }
    }

    private fun ServiceHarness.tap(text: String) =
        rootView.all().filterIsInstance<TextView>().first { it.text.toString() == text }.performClick()

    @Test
    fun theFirstCharacterComesFromThePressedCandidate() {
        val harness = ServiceHarness()
        harness.type("shiji")
        val pressed = harness.engine.candidates().withIndex().first { (index, candidate) ->
            index > 0 && candidate.text.length >= 2 && candidate.text[0] != harness.engine.candidates()[0].text[0]
        }
        harness.layOut()
        harness.keys.onCandidateLongPress(pressed.index, pressed.value.text, 10f, 10f)
        harness.tap("上屏首字")
        assertEquals(listOf(pressed.value.text.take(1)), harness.committed)
    }

    @Test
    fun backAndVolumeOnAStripThatOnlyShowedANoticeAreHarmless() {
        val harness = ServiceHarness()
        harness.layOut()
        val strip = harness.candidateStrip
        strip.setCandidates("notice", emptyList())
        strip.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(137, View.MeasureSpec.EXACTLY)
        )
        strip.layout(0, 0, 1080, 137)
        for (key in listOf(KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN)) {
            harness.service.onKeyDown(key, KeyEvent(KeyEvent.ACTION_DOWN, key))
            harness.service.onKeyUp(key, KeyEvent(KeyEvent.ACTION_UP, key))
        }
        assertEquals(emptyList<String>(), harness.committed)
    }
}
