/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.graphics.Canvas
import android.graphics.Paint
import android.text.InputType
import android.view.View
import app.msime.android.keyboard.KeyAction
import app.msime.android.keyboard.KeyboardLayouts
import app.msime.android.keyboard.KeyboardView
import app.msime.android.keyboard.SpokenNode
import app.msime.android.settings.SettingsStore
import org.junit.Assert.assertFalse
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

    @Suppress("UNCHECKED_CAST")
    private fun ServiceHarness.spoken(): List<String> {
        val method = KeyboardView::class.java.getDeclaredMethod("spokenKeys").also { it.isAccessible = true }
        return (method.invoke(keyboardView) as List<SpokenNode>).map { it.name }
    }

    private fun assertBlankSpaceIsSpoken(expected: String, harness: ServiceHarness) {
        val words = harness.words()
        assertTrue("$expected in $words", expected in words)
        assertFalse("空格 in $words", "空格" in words)
        val spoken = harness.spoken()
        assertTrue("$expected in $spoken", spoken.any { expected in it })
    }

    private fun assertGridSpaceIsBlank(harness: ServiceHarness) {
        val words = harness.words()
        assertFalse("空格 in $words", "空格" in words)
        assertFalse("拼音 in $words", "拼音" in words)
        val spoken = harness.spoken()
        assertTrue("$spoken", spoken.any { it.startsWith("空格") })
    }

    @Test
    fun fullPinyinIsOnlySpoken() = assertBlankSpaceIsSpoken("拼音", typing(0))

    @Test
    fun doublePinyinSchemeIsOnlySpoken() = assertBlankSpaceIsSpoken("小鹤双拼", typing(1))

    @Test
    fun wubiIsOnlySpoken() = assertBlankSpaceIsSpoken("五笔", typing(2))

    @Test
    fun zhuyinIsOnlySpoken() = assertBlankSpaceIsSpoken("注音", typing(3))

    @Test
    fun englishIsOnlySpoken() {
        val harness = typing(2)
        harness.press(KeyAction.Language)
        assertBlankSpaceIsSpoken("English", harness)
    }

    @Test
    fun japaneseIsOnlySpoken() {
        val harness = typing(2)
        harness.press(KeyAction.Language, KeyboardLayouts.ACTION_LONG_PRESS)
        harness.choose("日文")
        assertBlankSpaceIsSpoken("日本語", harness)
    }

    @Test
    fun aChangeOfSchemeIsSpokenAtOnce() {
        val harness = typing(0)
        harness.words()
        harness.press(KeyAction.Language)
        SettingsStore(application).setChineseScheme(2)
        harness.press(KeyAction.Language)
        assertBlankSpaceIsSpoken("五笔", harness)
    }

    @Test
    fun theNineKeySpaceShowsItsLabel() {
        SettingsStore(application).setKeyboardType(SettingsStore.KEYBOARD_9)
        assertBlankSpaceIsSpoken("拼音", typing(0))
    }

    @Test
    fun theNumberGridSpaceIsBlank() {
        val harness = typing(0)
        harness.press(KeyAction.NumberGrid)
        assertGridSpaceIsBlank(harness)
    }

    @Test
    fun theNumberFieldSpaceIsBlank() = assertGridSpaceIsBlank(ServiceHarness(InputType.TYPE_CLASS_NUMBER))

    @Test
    fun thePhoneFieldSpaceIsBlank() = assertGridSpaceIsBlank(ServiceHarness(InputType.TYPE_CLASS_PHONE))
}
