/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import app.msime.android.keyboard.KeyAction
import app.msime.android.keyboard.fittingLabel
import app.msime.android.settings.SettingsStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-mdpi")
class SpaceNameServiceTest {
    private class Words : Canvas() {
        val drawn = mutableListOf<String>()

        override fun drawText(text: String, x: Float, y: Float, paint: Paint) {
            drawn.add(text)
        }
    }

    private fun ServiceHarness.words(): List<String> {
        val view: View = keyboardView
        view.measure(
            View.MeasureSpec.makeMeasureSpec(411, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(300, View.MeasureSpec.AT_MOST)
        )
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
        return Words().also(view::draw).drawn
    }

    private fun typing(scheme: Int): ServiceHarness {
        SettingsStore(application).setChineseScheme(scheme)
        return ServiceHarness()
    }

    private fun assertSpaceSays(expected: String, harness: ServiceHarness) {
        val words = harness.words()
        assertTrue("$expected in $words", expected in words)
    }

    @Test
    fun fullPinyinIsNamed() = assertSpaceSays("拼音", typing(0))

    @Test
    fun doublePinyinNamesItsScheme() = assertSpaceSays("小鹤双拼", typing(1))

    @Test
    fun wubiIsNamed() = assertSpaceSays("五笔", typing(2))

    @Test
    fun zhuyinIsNamed() = assertSpaceSays("注音", typing(3))

    @Test
    fun englishIsNamed() {
        val harness = typing(2)
        harness.press(KeyAction.Language)
        assertSpaceSays("English", harness)
    }

    @Test
    fun japaneseIsNamed() {
        val harness = typing(2)
        harness.press(KeyAction.Language, app.msime.android.keyboard.KeyboardLayouts.ACTION_LONG_PRESS)
        harness.choose("日文")
        assertSpaceSays("日本語", harness)
    }

    @Test
    fun aChangeOfSchemeShowsAtOnce() {
        val harness = typing(0)
        harness.words()
        harness.press(KeyAction.Language)
        SettingsStore(application).setChineseScheme(2)
        harness.press(KeyAction.Language)
        assertSpaceSays("五笔", harness)
    }

    @Test
    fun aNameWiderThanTheSpaceBarIsShortened() {
        val perLetter = { text: String -> text.length * 10f }
        assertEquals("小鹤双拼", fittingLabel("小鹤双拼", "双拼", 40f, perLetter))
        assertEquals("双拼", fittingLabel("小鹤双拼", "双拼", 39f, perLetter))
    }
}
