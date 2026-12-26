/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.text.InputType
import android.view.KeyEvent
import app.msime.android.core.MsimeInputService
import app.msime.android.data.RecentItems
import app.msime.android.editor.Editors
import app.msime.android.engine.convertText
import app.msime.android.keyboard.ExpandedCandidateView
import app.msime.android.keyboard.KeyAction
import app.msime.android.keyboard.KeyboardLayouts
import app.msime.android.settings.SettingKeys
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ServiceTest {
    @Test
    fun recognisedTextConvertsThroughTheSessionLikeOtherCandidates() {
        settingsPreferences().edit().putBoolean(SettingKeys.InputCharacterSet.STORAGE, true).commit()
        val engine = ServiceHarness().engine
        var waited = 0
        while (engine.convertText("软") == "软" && waited++ < 600) Thread.sleep(50)
        assertEquals("軟", engine.convertText("软"))
        assertEquals("a中", engine.convertText("a中"))
    }

    private fun setting(key: String, value: Any) {
        val editor = settingsPreferences().edit()
        when (value) {
            is Boolean -> editor.putBoolean(key, value)
            is Int -> editor.putInt(key, value)
            else -> editor.putString(key, value as String)
        }
        editor.commit()
    }

    @Test
    fun spaceCommitsTheFirstCandidate() {
        val keyboard = ServiceHarness()
        keyboard.type("nihao")
        keyboard.press(KeyAction.Space)
        assertEquals(listOf("你好"), keyboard.committed)
    }

    @Test
    fun theCandidateBarShowsWhileComposing() {
        val keyboard = ServiceHarness()
        assertFalse(keyboard.candidateBarShown())

        keyboard.type("ni")

        assertTrue(keyboard.candidateBarShown())
    }

    @Test
    fun theKeyboardKeepsLearnedWordsInTheUserDataDirectory() {
        val keyboard = ServiceHarness()
        keyboard.type("shi")
        val picked = keyboard.engine.candidates()[1].text
        keyboard.keys.onCandidateSelected(1)
        keyboard.service.onDestroy()

        val kept = File(application.filesDir, "userdata").walkTopDown().filter { it.isFile }
        assertTrue(kept.any { it.readText().contains(picked) })
    }

    @Test
    fun theApostropheAlternateDividesSyllablesInsideAComposition() {
        val keyboard = ServiceHarness()
        keyboard.type("xi")
        keyboard.press(KeyAction.Literal("'"))
        keyboard.type("an")
        assertEquals(emptyList<String>(), keyboard.committed)
        assertEquals("xi'an", keyboard.engine.raw())
        keyboard.press(KeyAction.Space)
        assertEquals(listOf("西安"), keyboard.committed)
    }

    @Test
    fun theApostropheAlternateIsTheChineseQuoteWithNothingComposing() {
        val keyboard = ServiceHarness()
        keyboard.press(KeyAction.Literal("'"))
        assertEquals(listOf("‘"), keyboard.committed)
    }

    @Test
    fun tappingACandidateCommitsThatOneAndLearnsIt() {
        val keyboard = ServiceHarness()
        keyboard.type("shi")
        val second = keyboard.engine.candidates()[1].text
        keyboard.keys.onCandidateSelected(1)
        assertEquals(listOf(second), keyboard.committed)
        keyboard.service.onFinishInputView(false)
        keyboard.type("shi")
        assertEquals(second, keyboard.engine.candidates().first().text)
    }

    @Test
    fun pairedPunctuationLeavesTheCursorBetweenThePair() {
        val field = Editors.direct()
        val keyboard = ServiceHarness(editor = field)
        keyboard.press(KeyAction.Punctuation('('))
        assertEquals("（|）", field.marked)
        assertEquals(listOf("commitText （", "commitText ）"), keyboard.edits)
    }

    @Test
    fun traditionalOutputFollowsThePublishedKey() {
        setting("opt_traditional", true)
        val keyboard = ServiceHarness()
        keyboard.type("guojia")
        keyboard.press(KeyAction.Space)
        assertEquals(listOf("國家"), keyboard.committed)
    }

    @Test
    fun aQuickPhraseKeepsItsWholeText() {
        setting("quick_phrases", "zz\thello, world")
        val keyboard = ServiceHarness()
        keyboard.type("zz")
        assertTrue(keyboard.engine.candidates().any { it.text == "hello, world" })
    }

    @Test
    fun pickedSymbolsAreRememberedInTheRecentStore() {
        val keyboard = ServiceHarness()
        keyboard.press(KeyAction.Symbols)
        keyboard.unified.onItemTap(0, "※")
        assertEquals(listOf("※"), RecentItems(application).list())
    }

    @Test
    fun aPasswordFieldTakesLettersDirectly() {
        val keyboard = ServiceHarness(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        keyboard.type("ni")
        keyboard.press(KeyAction.Space)
        assertEquals(listOf("commitText n", "commitText i", "commitText  "), keyboard.edits)
    }

    @Test
    fun turningLearningOffKeepsTheDictionaryUntouched() {
        setting("opt_learning", false)
        val keyboard = ServiceHarness()
        keyboard.type("shi")
        val second = keyboard.engine.candidates()[1].text
        keyboard.keys.onCandidateSelected(1)
        keyboard.service.onFinishInputView(false)
        keyboard.type("shi")
        assertEquals(second, keyboard.engine.candidates()[1].text)
    }

    @Test
    fun candidatesArriveWithEveryFieldFromTheEngine() {
        val keyboard = ServiceHarness()
        keyboard.type("nihao")
        val first = keyboard.engine.candidates().first()
        assertEquals(
            listOf("你好", "nihao", "quanpin", 5),
            listOf(first.text, first.annotation, first.source, first.consumed)
        )
    }

    @Test
    fun eachWubiVersionLoadsItsOwnTable() {
        val tables = (0..2).map { version ->
            setting("chinese_scheme", 2)
            setting("wubi_version", version)
            val keyboard = ServiceHarness()
            keyboard.type("tt")
            keyboard.engine.candidates().map { it.text }.also { keyboard.service.onDestroy() }
        }
        assertEquals(listOf("笔", "秩", "笔"), tables.map { it.first() })
        assertNotEquals(tables[0], tables[2])
    }

    @Test
    fun swipingTheSpaceBarMovesTheCursor() {
        val keyboard = ServiceHarness()
        keyboard.press(KeyAction.Space, KeyboardLayouts.ACTION_SWIPE_LEFT)
        keyboard.press(KeyAction.Space, KeyboardLayouts.ACTION_SWIPE_RIGHT)
        assertEquals(listOf("key ${KeyEvent.KEYCODE_DPAD_LEFT}", "key ${KeyEvent.KEYCODE_DPAD_RIGHT}"), keyboard.edits)
    }

    @Test
    fun deleteShortensTheCompositionBeforeTouchingTheEditor() {
        val keyboard = ServiceHarness()
        keyboard.type("ni")
        keyboard.press(KeyAction.Delete)
        assertEquals("setComposingText n", keyboard.edits.last())
        keyboard.press(KeyAction.Delete)
        keyboard.press(KeyAction.Delete)
        assertEquals("key ${KeyEvent.KEYCODE_DEL}", keyboard.edits.last())
        assertEquals(emptyList<String>(), keyboard.committed)
    }

    @Test
    fun spaceAfterChinesePunctuationTurnsItIntoTheEnglishOne() {
        val keyboard = ServiceHarness()
        keyboard.press(KeyAction.Punctuation(','))
        keyboard.press(KeyAction.Space)
        assertEquals(listOf("commitText ，", "delete 1", "commitText ,"), keyboard.edits)
    }

    @Test
    fun shiftCapitalisesOneLetter() {
        val keyboard = ServiceHarness(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        keyboard.press(KeyAction.Shift)
        keyboard.type("ab")
        assertEquals(listOf("A", "b"), keyboard.committed)
    }

    @Test
    fun wubiSettingsReachTheEngine() {
        setting("chinese_scheme", 2)
        setting("input.wubi_mixed_pinyin", true)
        setting("input.wubi_code_hint", true)
        setting("input.wubi_four_code_auto_commit", false)
        setting("input.wubi_fifth_code_top_commit", false)
        setting("input.wubi_z_mode", "wildcard")
        val keyboard = ServiceHarness()
        val applied = listOf(
            "input.wubi_mixed_pinyin",
            "input.wubi_code_hint",
            "input.wubi_four_code_auto_commit",
            "input.wubi_fifth_code_top_commit",
            "input.wubi_z_mode"
        ).map { keyboard.engine.getOptionByKey(it) }
        assertEquals(listOf(1, 1, 0, 0, 1), applied)
    }

    @Test
    fun aSoleFourLetterWubiCodeReachesTheEditor() {
        setting("chinese_scheme", 2)
        val keyboard = ServiceHarness()
        keyboard.type("eedc")
        assertEquals(listOf("朋友"), keyboard.committed)
    }

    @Test
    fun theExpandedGridIsToldWhenCommentsAreTurnedOff() {
        setting(SettingKeys.AndroidShowCandidateComment.STORAGE, false)
        val keyboard = ServiceHarness()
        val grid = MsimeInputService::class.java.getDeclaredField("expandedView")
            .also { it.isAccessible = true }
            .get(keyboard.service) as ExpandedCandidateView
        val shown = ExpandedCandidateView::class.java.getDeclaredField("showComment").also { it.isAccessible = true }
        assertEquals(false, shown.get(grid))
    }
}
