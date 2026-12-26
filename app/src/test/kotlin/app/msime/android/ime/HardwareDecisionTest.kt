/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.view.KeyEvent
import app.msime.android.core.MsimeEngine
import app.msime.android.engine.JapaneseForm
import app.msime.android.engine.PagingGroup
import app.msime.android.ime.HardwareAction.Backspace
import app.msime.android.ime.HardwareAction.Cancel
import app.msime.android.ime.HardwareAction.ClosePanel
import app.msime.android.ime.HardwareAction.CommitHighlighted
import app.msime.android.ime.HardwareAction.CommitJapanese
import app.msime.android.ime.HardwareAction.CommitQuanpin
import app.msime.android.ime.HardwareAction.CommitThenPass
import app.msime.android.ime.HardwareAction.Consume
import app.msime.android.ime.HardwareAction.DeleteForward
import app.msime.android.ime.HardwareAction.Enter
import app.msime.android.ime.HardwareAction.EscapeToEnglish
import app.msime.android.ime.HardwareAction.Feed
import app.msime.android.ime.HardwareAction.FeedPaged
import app.msime.android.ime.HardwareAction.Keyed
import app.msime.android.ime.HardwareAction.MoveCaret
import app.msime.android.ime.HardwareAction.MoveHighlight
import app.msime.android.ime.HardwareAction.Page
import app.msime.android.ime.HardwareAction.PassThrough
import app.msime.android.ime.HardwareAction.Punctuate
import app.msime.android.ime.HardwareAction.PunctuationLocked
import app.msime.android.ime.HardwareAction.SchemeKey
import app.msime.android.ime.HardwareAction.SelectAt
import app.msime.android.ime.HardwareAction.SelectEdge
import app.msime.android.ime.HardwareAction.SelectOnPage
import app.msime.android.ime.HardwareAction.Toggle
import app.msime.android.settings.SettingsStore
import app.msime.android.testing.FakeContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class HardwareDecisionTest {
    private val settings = SettingsStore(FakeContext())

    private val idle = HardwareScreen(shuangpinCodes = false, fullPinyin = true)
    private val typing =
        idle.copy(composing = true, raw = "nihao", candidates = List(12) { "你好" }, pageSize = 5)
    private val japanese = typing.copy(mode = MsimeEngine.MODE_JAPANESE)
    private val english = typing.copy(mode = MsimeEngine.MODE_ENGLISH)
    private val zhuyin = typing.copy(fullPinyin = false, zhuyin = true)
    private val shuangpin = typing.copy(shuangpinCodes = true, fullPinyin = false)

    private fun key(code: Int) = Stroke(code)

    private fun char(value: Char) = Stroke(KeyEvent.KEYCODE_UNKNOWN, value)

    private fun decide(
        stroke: Stroke,
        screen: HardwareScreen,
        highlight: Int = 0,
        pagedBy: PagingGroup? = null,
        minusHeld: Boolean = false
    ) = HardwareDecision.press(
        stroke,
        HardwareContext(screen, highlight, pagedBy, minusHeld),
        HardwareBindings.read(settings)
    )

    private fun release(code: Int, screen: HardwareScreen, held: Long = 100) =
        HardwareDecision.release(code, held, HardwareContext(screen), HardwareBindings.read(settings))

    private fun table(screen: HardwareScreen, vararg rows: Pair<Stroke, HardwareAction>) {
        for ((stroke, expected) in rows) assertEquals("$stroke", expected, decide(stroke, screen))
    }

    private fun on(key: String) = settings.setBool(key, true)

    private fun off(key: String) = settings.setBool(key, false)

    private fun punct(value: Char) = Feed(value, Punctuate(value, literal = false))

    @Test
    fun compositionKeys() = table(
        typing,
        key(KeyEvent.KEYCODE_SPACE) to CommitHighlighted,
        key(KeyEvent.KEYCODE_ENTER) to Enter,
        key(KeyEvent.KEYCODE_NUMPAD_ENTER) to Enter,
        key(KeyEvent.KEYCODE_ENTER).copy(shift = true) to Enter,
        key(KeyEvent.KEYCODE_DEL) to Backspace,
        key(KeyEvent.KEYCODE_ESCAPE) to Cancel,
        key(KeyEvent.KEYCODE_DPAD_LEFT) to MoveHighlight(-1),
        key(KeyEvent.KEYCODE_DPAD_UP) to MoveHighlight(-1),
        key(KeyEvent.KEYCODE_DPAD_RIGHT) to MoveHighlight(1),
        key(KeyEvent.KEYCODE_DPAD_DOWN) to MoveHighlight(1),
        key(KeyEvent.KEYCODE_FORWARD_DEL) to PassThrough,
        key(KeyEvent.KEYCODE_F6) to PassThrough,
        key(KeyEvent.KEYCODE_MOVE_HOME) to PassThrough,
        char('a') to punct('a'),
        char('1') to Feed('1', SelectOnPage(0)),
        char('9') to Feed('9', Consume),
        char('0') to punct('0'),
        char(';') to punct(';'),
        char('\'') to punct('\'')
    )

    @Test
    fun keysWithoutAComposition() = table(
        idle,
        key(KeyEvent.KEYCODE_SPACE) to PassThrough,
        key(KeyEvent.KEYCODE_ENTER) to PassThrough,
        key(KeyEvent.KEYCODE_DEL) to PassThrough,
        key(KeyEvent.KEYCODE_ESCAPE) to PassThrough,
        key(KeyEvent.KEYCODE_DPAD_LEFT) to PassThrough,
        key(KeyEvent.KEYCODE_TAB) to PassThrough,
        key(KeyEvent.KEYCODE_PAGE_DOWN) to PassThrough,
        char('n') to Feed('n', PassThrough),
        char('N') to Feed('N', PassThrough),
        char('1') to Feed('1', PassThrough),
        char(',') to punct(','),
        char('-') to punct('-'),
        char('[') to punct('['),
        char(';') to punct(';')
    )

    @Test
    fun passwordFieldsAndAnUnloadedEngineLeaveEveryKeyToTheApplication() {
        for (screen in listOf(idle.copy(direct = true), idle.copy(ready = false))) {
            table(
                screen,
                char('n') to PassThrough,
                char(',') to PassThrough,
                key(KeyEvent.KEYCODE_SPACE) to PassThrough
            )
        }
    }

    @Test
    fun unboundModifierCombinationsGoToTheApplication() {
        for (screen in listOf(idle, typing)) {
            table(
                screen,
                char('a').copy(ctrl = true) to PassThrough,
                char('a').copy(alt = true) to PassThrough,
                char('a').copy(meta = true) to PassThrough,
                key(KeyEvent.KEYCODE_SPACE).copy(ctrl = true) to PassThrough,
                key(KeyEvent.KEYCODE_SPACE).copy(meta = true) to PassThrough,
                key(KeyEvent.KEYCODE_ENTER).copy(ctrl = true) to PassThrough,
                key(KeyEvent.KEYCODE_DEL).copy(alt = true) to PassThrough
            )
        }
    }

    @Test
    fun defaultShortcuts() {
        val password = idle.copy(direct = true, mode = MsimeEngine.MODE_ENGLISH)
        for (screen in listOf(idle, typing, password)) {
            val characterSet = if (screen.direct) PassThrough else Toggle(Shortcut.CHARACTER_SET)
            table(
                screen,
                key(KeyEvent.KEYCODE_SPACE).copy(ctrl = true, alt = true) to Toggle(Shortcut.LANGUAGE),
                key(KeyEvent.KEYCODE_E).copy(ctrl = true, shift = true) to Toggle(Shortcut.ENGLISH_CANDIDATES),
                key(KeyEvent.KEYCODE_SPACE).copy(ctrl = true, shift = true) to Toggle(Shortcut.FULL_WIDTH),
                key(KeyEvent.KEYCODE_PERIOD).copy(ctrl = true) to Toggle(Shortcut.PUNCTUATION),
                key(KeyEvent.KEYCODE_F).copy(ctrl = true, shift = true) to characterSet,
                key(KeyEvent.KEYCODE_R).copy(ctrl = true, shift = true) to PassThrough,
                key(KeyEvent.KEYCODE_F).copy(ctrl = true) to PassThrough
            )
        }
    }

    @Test
    fun theCharacterSetShortcutIsOnlyTakenInChineseMode() {
        val chord = key(KeyEvent.KEYCODE_F).copy(ctrl = true, shift = true)
        for (screen in listOf(idle, typing)) {
            for (mode in listOf(MsimeEngine.MODE_ENGLISH, MsimeEngine.MODE_JAPANESE)) {
                assertEquals(PassThrough, decide(chord, screen.copy(mode = mode)))
            }
        }
    }

    @Test
    fun aDigitBeyondThePageSelectsNothing() {
        val last = typing.copy(page = 2)
        assertEquals(Feed('2', SelectOnPage(1)), decide(char('2'), last, highlight = 10))
        assertEquals(Feed('3', Consume), decide(char('3'), last, highlight = 10))
        assertEquals(Feed('6', Consume), decide(char('6'), typing))
    }

    @Test
    fun numericFieldsKeepEveryPrintableKey() {
        val numeric = idle.copy(numeric = true)
        for (value in listOf('1', '.', ',', '-', '+', 'a', ' ')) {
            assertEquals("$value", PassThrough, decide(char(value), numeric))
        }
        assertEquals(PassThrough, decide(char('1'), numeric.copy(fullWidth = true)))
        assertEquals(CommitThenPass, decide(char('1'), numeric.copy(composing = true, raw = "ni")))
    }

    @Test
    fun charactersOutsideAsciiAndTheNumberPadPointStayAsTyped() {
        val pad = listOf(
            Stroke(KeyEvent.KEYCODE_NUMPAD_DOT, '.'),
            Stroke(KeyEvent.KEYCODE_NUMPAD_DIVIDE, '/')
        )
        for (stroke in pad + listOf(char('\u00A3'), char('\u0441'), char('\u00E9'))) {
            for (screen in listOf(idle, idle.copy(fullWidth = true), zhuyin.copy(composing = false, raw = ""))) {
                assertEquals("$stroke", PassThrough, decide(stroke, screen))
            }
            for (screen in listOf(typing, japanese, zhuyin)) {
                assertEquals("$stroke", CommitThenPass, decide(stroke, screen))
            }
        }
    }

    @Test
    fun fullWidthWidensDigitsSpaceAndRefusedLetters() {
        val wide = idle.copy(fullWidth = true)
        table(
            wide,
            char('1') to Feed('1', Keyed('1')),
            char(' ') to Keyed(' '),
            char('a') to Feed('a', Keyed('a')),
            char(',') to punct(',')
        )
        val english = wide.copy(mode = MsimeEngine.MODE_ENGLISH)
        assertEquals(PassThrough, decide(char(' '), english))
        assertEquals(Feed('1', PassThrough), decide(char('1'), english))
    }

    @Test
    fun aHeldShortcutDoesNotToggleAgain() {
        assertEquals(Consume, decide(key(KeyEvent.KEYCODE_PERIOD).copy(ctrl = true, repeat = 1), idle))
    }

    @Test
    fun shortcutSettingsRebindAndDisable() {
        off("keybindings.switch_language_ctrl_alt_space")
        off("keybindings.toggle_character_set_ctrl_shift_f")
        on("keybindings.toggle_japanese_ctrl_shift_r")
        settings.setString("keybindings.toggle_full_width", "")
        settings.setString("keybindings.toggle_punctuation", "Ctrl+Shift+KeyP")
        table(
            idle,
            key(KeyEvent.KEYCODE_SPACE).copy(ctrl = true, alt = true) to PassThrough,
            key(KeyEvent.KEYCODE_F).copy(ctrl = true, shift = true) to PassThrough,
            key(KeyEvent.KEYCODE_R).copy(ctrl = true, shift = true) to Toggle(Shortcut.JAPANESE),
            key(KeyEvent.KEYCODE_SPACE).copy(ctrl = true, shift = true) to PassThrough,
            key(KeyEvent.KEYCODE_PERIOD).copy(ctrl = true) to PassThrough,
            key(KeyEvent.KEYCODE_P).copy(ctrl = true, shift = true) to Toggle(Shortcut.PUNCTUATION)
        )
    }

    @Test
    fun aLockedPunctuationStyleCannotBeToggled() {
        for (lock in listOf("chinese", "english")) {
            settings.setString("input.punctuation_lock", lock)
            assertEquals(PunctuationLocked, decide(key(KeyEvent.KEYCODE_PERIOD).copy(ctrl = true), idle))
        }
    }

    @Test
    fun capsLockMeansEnglishPunctuationWhileTheStyleFollowsTheLanguage() {
        table(idle, char(',').copy(capsLock = true) to Feed(',', PassThrough))
        assertEquals(Feed(';', Punctuate(';', literal = true)), decide(char(';').copy(capsLock = true), typing))
        settings.setString("input.punctuation_lock", "chinese")
        table(idle, char(',').copy(capsLock = true) to punct(','))
    }

    @Test
    fun englishModePunctuationIsEnglishUnlessLockedToChinese() {
        val idleEnglish = idle.copy(mode = MsimeEngine.MODE_ENGLISH)
        table(idleEnglish, char(',') to Feed(',', PassThrough))
        table(english, char(';') to Feed(';', Punctuate(';', literal = true)))
        settings.setString("input.punctuation_lock", "chinese")
        table(idleEnglish, char(',') to punct(','))
    }

    @Test
    fun pagingKeys() = table(
        typing,
        char('-') to Feed('-', Page(-1, PagingGroup.MINUS_EQUAL)),
        char('=') to Feed('=', Page(1, PagingGroup.MINUS_EQUAL)),
        char(',') to Feed(',', Page(-1, PagingGroup.COMMA_PERIOD)),
        char('.') to Feed('.', Page(1, PagingGroup.COMMA_PERIOD)),
        key(KeyEvent.KEYCODE_TAB) to Page(1, PagingGroup.TAB),
        key(KeyEvent.KEYCODE_TAB).copy(shift = true) to Page(-1, PagingGroup.TAB),
        key(KeyEvent.KEYCODE_PAGE_UP) to Page(-1, PagingGroup.PAGE),
        key(KeyEvent.KEYCODE_PAGE_DOWN) to Page(1, PagingGroup.PAGE)
    )

    @Test
    fun bracketsPageOnlyWhenTurnedOn() {
        on("general.paging_brackets")
        table(
            typing,
            char('[') to Feed('[', Page(-1, PagingGroup.BRACKETS)),
            char(']') to Feed(']', Page(1, PagingGroup.BRACKETS))
        )
    }

    @Test
    fun pagingKeysTurnedOffKeepTheirOrdinaryMeaning() {
        off("general.paging_minus_equal")
        off("general.paging_comma_period")
        off("general.paging_tab")
        off("general.paging_page_up_down")
        table(
            typing,
            char('-') to punct('-'),
            char(',') to punct(','),
            key(KeyEvent.KEYCODE_TAB) to PassThrough,
            key(KeyEvent.KEYCODE_PAGE_UP) to PassThrough
        )
    }

    @Test
    fun pagingNeedsCandidates() = table(
        typing.copy(candidates = emptyList()),
        char('-') to punct('-'),
        key(KeyEvent.KEYCODE_TAB) to PassThrough
    )

    @Test
    fun arrowNavigationCanBeTurnedOff() {
        off("general.candidate_arrow_navigation")
        table(
            typing,
            key(KeyEvent.KEYCODE_DPAD_LEFT) to PassThrough,
            key(KeyEvent.KEYCODE_DPAD_DOWN) to PassThrough
        )
    }

    @Test
    fun wordToCharacterTakesTheBracketsByDefault() = table(
        typing,
        char('[') to Feed('[', SelectEdge(last = false)),
        char(']') to Feed(']', SelectEdge(last = true))
    )

    @Test
    fun wordToCharacterYieldsToPagingOnTheSameKeys() {
        settings.setString("input.word_to_character_keys", "minus_equal")
        table(typing, char('-') to Feed('-', Page(-1, PagingGroup.MINUS_EQUAL)), char('[') to punct('['))
        off("general.paging_minus_equal")
        table(typing, char('-') to Feed('-', SelectEdge(last = false)), char('=') to Feed('=', SelectEdge(last = true)))
    }

    @Test
    fun wordToCharacterNeedsAHanCandidateInChinese() {
        table(typing.copy(candidates = listOf("OK")), char('[') to punct('['))
        table(japanese, char('[') to punct('['))
        table(idle, char('[') to punct('['))
        off("input.word_to_character")
        table(typing, char('[') to punct('['))
    }

    @Test
    fun wordToCharacterLooksAtTheHighlightedCandidate() {
        val screen = typing.copy(candidates = listOf("OK", "好"))
        assertEquals(punct('['), decide(char('['), screen, highlight = 0))
        assertEquals(Feed('[', SelectEdge(last = false)), decide(char('['), screen, highlight = 1))
    }

    @Test
    fun semicolonAndQuoteSelectTheSecondAndThirdCandidate() {
        on("input.second_third_semicolon_quote")
        table(typing, char(';') to Feed(';', SelectAt(1)), char('\'') to punct('\''))
        table(shuangpin, char(';') to Feed(';', SelectAt(1)), char('\'') to Feed('\'', SelectAt(2)))
        on("input.quanpin_quote_selects_third")
        table(typing, char('\'') to SelectAt(2))
    }

    @Test
    fun secondAndThirdKeysStayOrdinaryWhereTheyDoNotApply() {
        on("input.second_third_semicolon_quote")
        for (screen in listOf(japanese, idle)) table(screen, char(';') to punct(';'))
        table(english, char(';') to Feed(';', Punctuate(';', literal = true)))
        table(typing.copy(candidates = listOf("一")), char(';') to punct(';'))
        table(shuangpin.copy(candidates = listOf("一", "二")), char('\'') to punct('\''))
    }

    @Test
    fun shiftEnterCommitsQuanpinUnderShuangpin() {
        assertEquals(CommitQuanpin, decide(key(KeyEvent.KEYCODE_ENTER).copy(shift = true), shuangpin))
        off("keybindings.commit_pinyin_shift_enter")
        assertEquals(Enter, decide(key(KeyEvent.KEYCODE_ENTER).copy(shift = true), shuangpin))
    }

    @Test
    fun escapeClosesAPanelBeforeItTouchesTheComposition() {
        assertEquals(ClosePanel, decide(key(KeyEvent.KEYCODE_ESCAPE), typing.copy(panelOpen = true)))
        assertEquals(ClosePanel, decide(key(KeyEvent.KEYCODE_ESCAPE), idle.copy(panelOpen = true)))
    }

    @Test
    fun escapeSwitchesToEnglishOnlyInVimApplications() {
        settings.setString("input.vim_mode_apps", "org.vim,com.termux")
        val vim = idle.copy(app = "com.termux")
        val escape = key(KeyEvent.KEYCODE_ESCAPE)
        assertEquals(EscapeToEnglish, decide(escape, vim))
        assertEquals(PassThrough, decide(escape, idle.copy(app = "com.other")))
        assertEquals(PassThrough, decide(escape, idle))
        assertEquals(PassThrough, decide(escape.copy(shift = true), vim))
        assertEquals(PassThrough, decide(escape.copy(ctrl = true), vim))
        assertEquals(PassThrough, decide(escape.copy(repeat = 1), vim))
        assertEquals(Cancel, decide(escape, typing.copy(app = "com.termux")))
        assertEquals(ClosePanel, decide(escape, vim.copy(panelOpen = true)))
        assertEquals(EscapeToEnglish, decide(escape, vim.copy(direct = true)))
    }

    @Test
    fun japaneseFunctionKeysAndCaret() = table(
        japanese,
        key(KeyEvent.KEYCODE_F6) to CommitJapanese(JapaneseForm.Hiragana),
        key(KeyEvent.KEYCODE_F7) to CommitJapanese(JapaneseForm.Katakana),
        key(KeyEvent.KEYCODE_F8) to CommitJapanese(JapaneseForm.HalfWidthKatakana),
        key(KeyEvent.KEYCODE_F9) to CommitJapanese(JapaneseForm.FullWidthLetters),
        key(KeyEvent.KEYCODE_DPAD_LEFT) to MoveCaret(-1),
        key(KeyEvent.KEYCODE_DPAD_RIGHT) to MoveCaret(1),
        key(KeyEvent.KEYCODE_DPAD_UP) to MoveHighlight(-1),
        key(KeyEvent.KEYCODE_DPAD_DOWN) to MoveHighlight(1),
        key(KeyEvent.KEYCODE_FORWARD_DEL) to DeleteForward,
        key(KeyEvent.KEYCODE_ENTER).copy(shift = true) to Enter,
        char(',') to punct(','),
        char('.') to punct('.'),
        char('=') to Feed('=', Page(1, PagingGroup.MINUS_EQUAL)),
        char('+') to Feed('+', Page(1, PagingGroup.MINUS_EQUAL))
    )

    @Test
    fun japaneseMinusIsTheLongVowelOnTheFirstPage() {
        val minus = char('-')
        assertEquals(punct('-'), decide(minus, japanese))
        assertEquals(Page(-1, PagingGroup.MINUS_EQUAL), decide(minus, japanese.copy(page = 1), highlight = 5))
        assertEquals(Consume, decide(minus, japanese, minusHeld = true))
        off("general.paging_minus_equal")
        assertEquals(punct('-'), decide(minus, japanese.copy(page = 1), highlight = 5))
    }

    @Test
    fun aLetterAfterPagingIsOfferedAsAHelperCode() {
        val second = typing.copy(page = 1)
        assertEquals(
            FeedPaged('e', PagingGroup.TAB, punct('e')),
            decide(char('e'), second, highlight = 5, pagedBy = PagingGroup.TAB)
        )
        assertEquals(punct('e'), decide(char('e'), typing, pagedBy = PagingGroup.TAB))
        assertEquals(punct('e'), decide(char('e'), second, highlight = 5))
        assertEquals(punct(';'), decide(char(';'), second, highlight = 5, pagedBy = PagingGroup.TAB))
    }

    @Test
    fun aLoneShiftSwitchesTheLanguage() {
        for (screen in listOf(idle, typing, idle.copy(direct = true))) {
            assertEquals(Toggle(Shortcut.LANGUAGE), release(KeyEvent.KEYCODE_SHIFT_LEFT, screen, held = 5000))
            assertEquals(PassThrough, release(KeyEvent.KEYCODE_CTRL_LEFT, screen))
        }
        off("keybindings.switch_language_shift")
        on("keybindings.switch_language_ctrl")
        assertEquals(PassThrough, release(KeyEvent.KEYCODE_SHIFT_RIGHT, idle))
        assertEquals(Toggle(Shortcut.LANGUAGE), release(KeyEvent.KEYCODE_CTRL_RIGHT, idle))
        assertEquals(PassThrough, release(KeyEvent.KEYCODE_CTRL_RIGHT, idle.copy(ready = false)))
    }

    @Test
    fun aQuickShiftOrControlSelectsTheSecondAndThirdCandidate() {
        on("input.second_third_shift")
        on("input.second_third_ctrl")
        assertEquals(SelectAt(1), release(KeyEvent.KEYCODE_SHIFT_LEFT, typing))
        assertEquals(SelectAt(2), release(KeyEvent.KEYCODE_SHIFT_RIGHT, typing))
        assertEquals(SelectAt(1), release(KeyEvent.KEYCODE_CTRL_LEFT, typing))
        assertEquals(SelectAt(2), release(KeyEvent.KEYCODE_CTRL_RIGHT, typing, held = 500))
        assertEquals(PassThrough, release(KeyEvent.KEYCODE_SHIFT_LEFT, typing, held = 501))
        assertEquals(Toggle(Shortcut.LANGUAGE), release(KeyEvent.KEYCODE_SHIFT_LEFT, idle))
        for (screen in listOf(japanese, zhuyin, english, typing.copy(candidates = listOf("一")))) {
            assertEquals(Toggle(Shortcut.LANGUAGE), release(KeyEvent.KEYCODE_SHIFT_LEFT, screen))
        }
    }

    @Test
    fun zhuyinKeysGoToTheSchemeAsAWhole() {
        for (stroke in listOf(char(';'), char('1'), key(KeyEvent.KEYCODE_SPACE), key(KeyEvent.KEYCODE_ENTER))) {
            for (screen in listOf(zhuyin, idle.copy(fullPinyin = false, zhuyin = true))) {
                assertEquals(SchemeKey(stroke, PassThrough), decide(stroke, screen))
            }
        }
        val escape = key(KeyEvent.KEYCODE_ESCAPE)
        assertEquals(SchemeKey(escape, PassThrough), decide(escape, zhuyin))
        assertEquals(ClosePanel, decide(escape, zhuyin.copy(panelOpen = true)))
    }

    @Test
    fun theZhuyinSchemeOnlyTakesKeysInChineseTyping() {
        val stroke = char('a')
        val screen = zhuyin.copy(mode = MsimeEngine.MODE_ENGLISH)
        assertEquals(decide(stroke, english), decide(stroke, screen))
        assertEquals(PassThrough, decide(stroke, zhuyin.copy(direct = true)))
        assertEquals(PassThrough, decide(Stroke(KeyEvent.KEYCODE_A, 'a', ctrl = true), zhuyin))
    }

    private val jis = japanese.copy(jis = true)

    private fun physical(scanCode: Int, shift: Boolean = false, ctrl: Boolean = false) =
        Stroke(KeyEvent.KEYCODE_UNKNOWN, 'x', shift = shift, ctrl = ctrl, scanCode = scanCode)

    @Test
    fun aJisKeyIsReadByWhereItIsNotByWhatItPrints() {
        for (screen in listOf(jis, jis.copy(composing = false, raw = "", candidates = emptyList()))) {
            table(
                screen,
                physical(30) to HardwareAction.Kana('ち'),
                physical(2) to HardwareAction.Kana('ぬ'),
                physical(4, shift = true) to HardwareAction.Kana('ぁ'),
                physical(12) to HardwareAction.Kana('ほ'),
                physical(26) to HardwareAction.Kana('゛'),
                physical(19, shift = true) to HardwareAction.Kana('す'),
                physical(89) to HardwareAction.Kana('ろ'),
                physical(124) to HardwareAction.Kana('ー')
            )
        }
    }

    @Test
    fun theShiftedJisMarksArePunctuation() {
        table(
            jis,
            physical(51, shift = true) to Punctuate(',', literal = false),
            physical(52, shift = true) to Punctuate('.', literal = false),
            physical(53, shift = true) to Punctuate('/', literal = false),
            physical(27, shift = true) to Punctuate('[', literal = false),
            physical(43, shift = true) to Punctuate(']', literal = false)
        )
    }

    @Test
    fun jisPositionsApplyOnlyToJapaneseKanaInputWithoutModifiers() {
        val kana = HardwareAction.Kana('ち')
        assertNotEquals(kana, decide(physical(30), japanese))
        assertNotEquals(kana, decide(physical(30), typing.copy(jis = true)))
        assertEquals(HardwareAction.PassThrough, decide(physical(30), jis.copy(direct = true)))
        assertNotEquals(kana, decide(physical(30, ctrl = true), jis))
        assertEquals(HardwareAction.CommitHighlighted, decide(Stroke(KeyEvent.KEYCODE_SPACE, ' ', scanCode = 57), jis))
    }

    @Test
    fun theNumberPadOffersItsDotAndSlashToAQuickModeFirst() {
        val screen = idle.copy(composing = true, raw = "v10", inQuickMode = true)
        val strokes = listOf(
            Stroke(KeyEvent.KEYCODE_NUMPAD_DOT, '.'),
            Stroke(KeyEvent.KEYCODE_NUMPAD_DIVIDE, '/')
        )

        for (stroke in strokes) {
            assertEquals(
                HardwareAction.Feed(stroke.char!!, HardwareAction.CommitThenPass),
                decide(stroke, screen)
            )
        }
    }

    @Test
    fun idleZhuyinKeysTheSchemeDeclinesAreStillWidened() {
        val wide = idle.copy(fullPinyin = false, zhuyin = true, fullWidth = true)
        for ((stroke, typed) in listOf(Stroke(KeyEvent.KEYCODE_SPACE, ' ') to ' ', char('!') to '!')) {
            assertEquals(SchemeKey(stroke, Keyed(typed)), decide(stroke, wide))
        }
        val space = Stroke(KeyEvent.KEYCODE_SPACE, ' ')
        assertEquals(SchemeKey(space, PassThrough), decide(space, zhuyin.copy(fullWidth = true)))
    }
}
