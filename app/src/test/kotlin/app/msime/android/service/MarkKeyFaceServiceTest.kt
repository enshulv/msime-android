/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import app.msime.android.R
import app.msime.android.ime.Surface
import app.msime.android.keyboard.KeyAction
import app.msime.android.keyboard.KeyboardLayouts
import app.msime.android.keyboard.KeyboardView
import app.msime.android.panels.HandwritingPanel
import app.msime.android.panels.ToolbarView
import app.msime.android.settings.ChineseScheme
import app.msime.android.settings.SettingKeys
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h800dp-mdpi")
class MarkKeyFaceServiceTest {
    private class Written : Canvas() {
        val texts = mutableListOf<Triple<String, Float, Float>>()

        override fun drawText(text: String, x: Float, y: Float, paint: Paint) {
            texts.add(Triple(text, x, y))
        }
    }

    private fun KeyboardView.privately(name: String) =
        KeyboardView::class.java.getDeclaredField(name).also { it.isAccessible = true }.get(this) as List<*>

    private fun KeyboardView.drawn(): Written {
        measure(
            View.MeasureSpec.makeMeasureSpec(411, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        layout(0, 0, measuredWidth, measuredHeight)
        return Written().also { draw(it) }
    }

    private fun ServiceHarness.face(action: KeyAction): String {
        val written = keyboardView.drawn()
        val rows = keyboardView.privately("rows").map { it as List<*> }
        val row = rows.indexOfFirst { line -> line.any { (it as KeyboardLayouts.Key).action == action } }
        val column = rows[row].indexOfFirst { (it as KeyboardLayouts.Key).action == action }
        val cell = (keyboardView.privately("keyRects")[row] as List<*>)[column] as RectF
        return written.texts.single { cell.contains(it.second, it.third) }.first
    }

    private fun ServiceHarness.pressed(mark: Char): String {
        press(KeyAction.Punctuation(mark))
        return committed.last()
    }

    private fun ServiceHarness.facesAndTyped(expected: String) {
        val faces = ",.".map { face(KeyAction.Punctuation(it)) }.joinToString("")
        assertEquals(expected, faces)
        assertEquals(expected, ",.".map { pressed(it) }.joinToString(""))
    }

    private fun put(key: String, value: Any) {
        val editor = settingsPreferences().edit()
        when (value) {
            is Boolean -> editor.putBoolean(key, value)
            is Int -> editor.putInt(key, value)
            else -> editor.putString(key, value as String)
        }
        editor.commit()
    }

    private fun punctuationOff() = put(SettingKeys.AndroidChinesePunctuation.STORAGE, false)

    private fun lock(value: String) = put("input.punctuation_lock", value)

    private fun english() = ServiceHarness().also { it.press(KeyAction.Language) }

    private fun japanese(): ServiceHarness {
        put("japanese_mode", true)
        return ServiceHarness()
    }

    private fun everyView(view: View): List<View> {
        val children = (view as? ViewGroup)?.let { group -> (0 until group.childCount).map(group::getChildAt) }
        return listOf(view) + children.orEmpty().flatMap(::everyView)
    }

    private fun ServiceHarness.tool(description: String) {
        everyView(rootView.findViewById<ToolbarView>(R.id.toolbar)).first { it.contentDescription == description }
            .performClick()
    }

    private fun ServiceHarness.periodBubble(): List<String> {
        press(KeyAction.Punctuation('.'), KeyboardLayouts.ACTION_LONG_PRESS)
        return menu()
    }

    @Test
    fun chineseKeysShowChineseMarks() = ServiceHarness().facesAndTyped("，。")

    @Test
    fun englishKeysShowAsciiMarks() = english().facesAndTyped(",.")

    @Test
    fun theFacesFollowTheLanguageBack() {
        val keyboard = english()
        keyboard.press(KeyAction.Language)
        keyboard.facesAndTyped("，。")
    }

    @Test
    fun chineseKeysWithChinesePunctuationOffShowAsciiMarks() {
        punctuationOff()
        ServiceHarness().facesAndTyped(",.")
    }

    @Test
    fun aLockToChineseMarksShowsThemOnTheEnglishKeyboard() {
        lock("chinese")
        english().facesAndTyped("，。")
    }

    @Test
    fun aLockToEnglishMarksShowsThemOnTheChineseKeyboard() {
        lock("english")
        ServiceHarness().facesAndTyped(",.")
    }

    @Test
    fun anAddressFieldShowsAsciiMarks() =
        ServiceHarness(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI).facesAndTyped(",.")

    @Test
    fun anEmailFieldShowsAsciiMarksUnderALockToChineseMarks() {
        lock("chinese")
        ServiceHarness(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS).facesAndTyped(",.")
    }

    @Test
    fun theFacesFollowTheFieldThatIsEntered() {
        val keyboard = ServiceHarness()
        keyboard.enterField(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
        keyboard.facesAndTyped(",.")
        keyboard.enterField(InputType.TYPE_CLASS_TEXT)
        keyboard.facesAndTyped("，。")
    }

    @Test
    fun theFacesFollowThePunctuationButton() {
        put("android.toolbar_items", "punct")
        val keyboard = ServiceHarness()
        keyboard.tool("中英标点")
        keyboard.facesAndTyped(",.")
    }

    @Test
    fun fullWidthEnglishPunctuationShowsFullWidthMarks() {
        punctuationOff()
        put(SettingKeys.AndroidFullWidth.STORAGE, true)
        ServiceHarness().facesAndTyped("，．")
    }

    @Test
    fun japaneseKeysShowJapaneseMarks() = japanese().facesAndTyped("、。")

    @Test
    fun japaneseKeysWithPunctuationOffShowAsciiMarks() {
        punctuationOff()
        japanese().facesAndTyped(",.")
    }

    @Test
    fun theJapaneseBubbleFollowsPunctuationOff() {
        punctuationOff()
        assertEquals(listOf("?", "!", "[", "]", "/", "~"), japanese().periodBubble())
    }

    @Test
    fun zhuyinKeysWithPunctuationOffShowAsciiMarks() {
        punctuationOff()
        put("chinese_scheme", ChineseScheme.ZHUYIN.stored)
        ServiceHarness().facesAndTyped(",.")
    }

    @Test
    fun theBubbleUnderALockToChineseMarksShowsChineseOnes() {
        lock("chinese")
        val offered = english().periodBubble()
        assertTrue(offered.toString(), "、" in offered && "?" !in offered)
    }

    @Test
    fun theBubbleInAnAddressFieldShowsAsciiMarks() {
        val keyboard = ServiceHarness(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
        val offered = keyboard.periodBubble()
        assertTrue(offered.toString(), "?" in offered && "？" !in offered)
    }

    @Test
    fun theCornerHintsInAnAddressFieldAreAscii() {
        val keyboard = ServiceHarness(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
        val texts = keyboard.keyboardView.drawn().texts.map { it.first }
        assertTrue(texts.toString(), "?" in texts && "？" !in texts)
    }

    private fun handwritingKeys(inputType: Int): List<String> {
        put(SettingKeys.AndroidHandwritingEnabled.STORAGE, true)
        val keyboard = ServiceHarness(inputType)
        val panel = keyboard.service.panelHost.available.single { it.title == "手写" }
        keyboard.openSurface(Surface.Custom(panel))
        val writing = (panel.view as ViewGroup).getChildAt(0) as HandwritingPanel
        val marks = setOf("，", "。", "？", "！", ",", ".", "?", "!")
        return everyView(writing).filterIsInstance<TextView>().filter { it.text.toString() in marks }.map {
            assertEquals(it.text.toString(), it.contentDescription.toString())
            it.text.toString()
        }
    }

    @Test
    fun theHandwritingKeysShowChineseMarks() =
        assertEquals(listOf("，", "。", "？", "！"), handwritingKeys(InputType.TYPE_CLASS_TEXT))

    @Test
    fun theHandwritingKeysInAnAddressFieldShowAsciiMarks() = assertEquals(
        listOf(",", ".", "?", "!"),
        handwritingKeys(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
    )
}
