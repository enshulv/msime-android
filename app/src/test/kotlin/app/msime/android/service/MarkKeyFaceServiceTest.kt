/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Looper
import android.text.InputType
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import app.msime.android.R
import app.msime.android.ime.Surface
import app.msime.android.keyboard.KeyAction
import app.msime.android.keyboard.KeyPopup
import app.msime.android.keyboard.KeyboardLayouts
import app.msime.android.keyboard.KeyboardView
import app.msime.android.panels.HandwritingPanel
import app.msime.android.panels.ToolbarView
import app.msime.android.settings.ChineseScheme
import app.msime.android.settings.SettingKeys
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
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

    private fun ServiceHarness.cellOf(action: KeyAction): RectF {
        val rows = keyboardView.privately("rows").map { it as List<*> }
        val row = rows.indexOfFirst { line -> line.any { (it as KeyboardLayouts.Key).action == action } }
        val column = rows[row].indexOfFirst { (it as KeyboardLayouts.Key).action == action }
        return (keyboardView.privately("keyRects")[row] as List<*>)[column] as RectF
    }

    private fun ServiceHarness.textsOn(action: KeyAction): List<String> {
        val written = keyboardView.drawn()
        val cell = cellOf(action)
        return written.texts.filter { cell.contains(it.second, it.third) }.map { it.first }
    }

    private fun ServiceHarness.face(action: KeyAction): String = textsOn(action).single()

    private fun ServiceHarness.touch(letter: Char, action: Int, moved: Float = 0f) {
        val cell = cellOf(KeyAction.Letter(letter))
        val event = MotionEvent.obtain(0, 0, action, cell.centerX(), cell.centerY() + moved, 0)
        keyboardView.onTouchEvent(event)
        event.recycle()
    }

    private fun ServiceHarness.swipedDown(letter: Char): String {
        keyboardView.drawn()
        touch(letter, MotionEvent.ACTION_DOWN)
        touch(letter, MotionEvent.ACTION_MOVE, 40f)
        touch(letter, MotionEvent.ACTION_UP, 40f)
        return committed.last()
    }

    private fun ServiceHarness.offeredByHolding(letter: Char): List<String> {
        keyboardView.drawn()
        touch(letter, MotionEvent.ACTION_DOWN)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1000))
        val items = KeyPopup::class.java.getDeclaredField("altItems").also { it.isAccessible = true }.get(keyPopup)
        return (items as Array<*>).map { it as String }
    }

    @Before
    fun drawTheCornerHints() = put(SettingKeys.AndroidKeyCornerHints.STORAGE, true)

    private fun fullWidthEnglishMarks() {
        punctuationOff()
        put(SettingKeys.AndroidFullWidth.STORAGE, true)
    }

    @Test
    fun aSymbolSwipedOnTheLockedEnglishKeyboardIsChineseLikeItsHint() {
        lock("chinese")
        val keyboard = english()
        assertTrue("？" in keyboard.textsOn(KeyAction.Letter('m')))
        assertEquals("？", keyboard.swipedDown('m'))
    }

    @Test
    fun aMarkChosenFromALetterOnTheLockedEnglishKeyboardIsChinese() {
        lock("chinese")
        val keyboard = english()
        keyboard.press(KeyAction.Literal("("))
        assertEquals("（", keyboard.committed.last())
    }

    @Test
    fun aSwipedSymbolOnTheEnglishKeyboardStaysAsciiWithoutTheLock() {
        val keyboard = english()
        assertTrue("?" in keyboard.textsOn(KeyAction.Letter('m')))
        assertEquals("?", keyboard.swipedDown('m'))
    }

    @Test
    fun fullWidthEnglishMarksShowFullWidthOnTheCornerHints() {
        fullWidthEnglishMarks()
        val keyboard = ServiceHarness()
        assertTrue("？" in keyboard.textsOn(KeyAction.Letter('m')))
        assertEquals("？", keyboard.swipedDown('m'))
    }

    @Test
    fun fullWidthEnglishMarksShowFullWidthInTheLetterBubble() {
        fullWidthEnglishMarks()
        val offered = ServiceHarness().offeredByHolding('k')
        assertTrue(offered.toString(), "［" in offered && "[" !in offered)
    }

    @Test
    fun fullWidthEnglishMarksShowFullWidthInThePeriodBubble() {
        fullWidthEnglishMarks()
        val offered = ServiceHarness().periodBubble()
        assertTrue(offered.toString(), "？" in offered && "?" !in offered)
    }

    @Test
    fun anAddressFieldTypesASwipedSymbolInHalfWidthUnderFullWidth() {
        fullWidthEnglishMarks()
        val keyboard = ServiceHarness(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
        assertTrue("?" in keyboard.textsOn(KeyAction.Letter('m')))
        assertEquals("?", keyboard.swipedDown('m'))
    }

    @Test
    fun theLockToChineseMarksLeavesTheJapaneseKeyboardAlone() {
        lock("chinese")
        val keyboard = japanese()
        assertTrue("?" in keyboard.textsOn(KeyAction.Letter('m')))
        assertEquals("?", keyboard.swipedDown('m'))
    }

    @Test
    fun theNineKeyOnePreviewShowsTheSameMarksAsTheKey() {
        put("keyboard_type", 1)
        val keyboard = english()
        keyboard.keyboardView.drawn()
        val cell = keyboard.cellOf(KeyAction.Digit('1'))
        val event = MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, cell.centerX(), cell.centerY(), 0)
        keyboard.keyboardView.onTouchEvent(event)
        event.recycle()
        val previewed = keyboard.overlayTexts()
        assertTrue(previewed.toString(), ",.?!" in previewed)
    }

    private fun ServiceHarness.overlayTexts(): List<String> {
        val written = Written()
        val group = overlay as ViewGroup
        (0 until group.childCount).forEach { group.getChildAt(it).draw(written) }
        return written.texts.map { it.first }
    }

    private fun nineOneHint(inputType: Int = InputType.TYPE_CLASS_TEXT, english: Boolean = false): List<String> {
        put("keyboard_type", 1)
        val keyboard = ServiceHarness(inputType)
        if (english) keyboard.press(KeyAction.Language)
        return keyboard.textsOn(KeyAction.Digit('1'))
    }

    @Test
    fun theNineKeyOneShowsTheChineseMarks() = assertEquals(listOf("1", "，。？！"), nineOneHint())

    @Test
    fun theNineKeyOneShowsAsciiMarksInEnglish() = assertEquals(listOf("1", ",.?!"), nineOneHint(english = true))

    @Test
    fun theNineKeyOneShowsAsciiMarksInAnAddressField() = assertEquals(
        listOf("1", ",.?!"),
        nineOneHint(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
    )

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
        everyView(rootView.findViewById<ToolbarView>(R.id.toolbar)).first {
            it.contentDescription?.toString()?.substringBefore('，') ==
                description
        }
            .performClick()
    }

    private fun ServiceHarness.periodBubble(): List<String> {
        keyboardView.drawn()
        val cell = cellOf(KeyAction.Punctuation('.'))
        val event = MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, cell.centerX(), cell.centerY(), 0)
        keyboardView.onTouchEvent(event)
        event.recycle()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1000))
        val items = KeyPopup::class.java.getDeclaredField("altItems").also { it.isAccessible = true }.get(keyPopup)
        return (items as Array<*>).map { it as String }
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

    private fun japaneseFullWidth(): ServiceHarness {
        put(SettingKeys.AndroidFullWidth.STORAGE, true)
        return japanese()
    }

    @Test
    fun theJapaneseCornerHintsUnderFullWidthAreWhatSwipingTypes() {
        val keyboard = japaneseFullWidth()
        assertTrue("？" in keyboard.textsOn(KeyAction.Letter('m')))
        assertEquals("？", keyboard.swipedDown('m'))
    }

    @Test
    fun theJapaneseBubbleUnderFullWidthShowsFullWidth() {
        val offered = japaneseFullWidth().offeredByHolding('k')
        assertTrue(offered.toString(), "［" in offered && "[" !in offered)
    }

    private fun handwriting(): Pair<ServiceHarness, HandwritingPanel> {
        put(SettingKeys.AndroidHandwritingEnabled.STORAGE, true)
        val keyboard = ServiceHarness()
        val panel = keyboard.service.panelHost.available.single { it.title == "手写" }
        keyboard.openSurface(Surface.Custom(panel))
        return keyboard to (panel.view as ViewGroup).getChildAt(0) as HandwritingPanel
    }

    private fun HandwritingPanel.shows(mark: String) =
        everyView(this).filterIsInstance<TextView>().any { it.text.toString() == mark }

    @Test
    fun theHandwritingKeysFollowTheToolbarPunctuationSwitch() {
        put("android.toolbar_items", "punct")
        val (keyboard, writing) = handwriting()
        assertTrue(writing.shows("，"))
        keyboard.tool("中英标点")
        assertTrue(writing.shows(",") && !writing.shows("，"))
    }

    private fun microsoftShuangpin(): ServiceHarness {
        put(SettingKeys.InputSchema.STORAGE, ChineseScheme.SHUANGPIN.stored)
        put("shuangpin_scheme", 3)
        return ServiceHarness()
    }

    @Test
    fun theShuangpinSemicolonKeyShowsTheMarkItTypesWhenNothingIsComposed() {
        val keyboard = microsoftShuangpin()
        assertEquals("；", keyboard.face(KeyAction.Punctuation(';')))
        assertEquals("；", keyboard.pressed(';'))
    }

    @Test
    fun theShuangpinSemicolonKeyShowsItsLetterWhileComposing() {
        val keyboard = microsoftShuangpin()
        keyboard.type("b")
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        assertEquals(";", keyboard.face(KeyAction.Punctuation(';')))
    }
}
