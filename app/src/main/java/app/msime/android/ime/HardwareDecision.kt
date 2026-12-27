/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.view.KeyEvent
import app.msime.android.core.MsimeEngine
import app.msime.android.engine.JapaneseForm
import app.msime.android.engine.PagingGroup
import app.msime.android.keyboard.JisKana
import app.msime.android.settings.KeyChord

object HardwareDecision {
    private const val SELECT_HOLD_MILLIS = 500L

    fun press(stroke: Stroke, context: HardwareContext, bindings: HardwareBindings): HardwareAction {
        val screen = context.screen
        if (!screen.ready || stroke.meta) return HardwareAction.PassThrough
        if (stroke.ctrl || stroke.alt) return shortcut(stroke, screen, bindings)
        if (screen.numeric && stroke.typed() != null) return commitFirst(screen)
        if (keptHalfWidth(stroke)) return halfWidth(stroke, screen)
        if (takenByScheme(stroke, screen)) return schemeKey(stroke, screen, bindings)
        if (stroke.keyCode == KeyEvent.KEYCODE_ESCAPE) return escape(stroke, screen, bindings)
        if (screen.direct) return HardwareAction.PassThrough
        jisKey(stroke, screen)?.let { return it }
        return if (screen.composing) composing(stroke, context, bindings) else idle(stroke, screen, bindings)
    }

    private fun jisKey(stroke: Stroke, screen: HardwareScreen): HardwareAction? {
        if (!screen.jis || screen.mode != MsimeEngine.MODE_JAPANESE) return null
        val face = JisKana.face(stroke.scanCode, stroke.shift) ?: return null
        val mark = JisKana.asciiMark(face) ?: return HardwareAction.Kana(face)
        return HardwareAction.Punctuate(mark, literal = false)
    }

    fun release(keyCode: Int, heldMillis: Long, context: HardwareContext, bindings: HardwareBindings): HardwareAction {
        val screen = context.screen
        if (!screen.ready) return HardwareAction.PassThrough
        val shift = keyCode == KeyEvent.KEYCODE_SHIFT_LEFT || keyCode == KeyEvent.KEYCODE_SHIFT_RIGHT
        val selects = if (shift) bindings.shiftSelects else bindings.ctrlSelects
        val left = keyCode == KeyEvent.KEYCODE_SHIFT_LEFT || keyCode == KeyEvent.KEYCODE_CTRL_LEFT
        val index = if (left) 1 else 2
        if (selects && offersSelection(screen, index)) {
            return if (heldMillis <= SELECT_HOLD_MILLIS) HardwareAction.SelectAt(index) else HardwareAction.PassThrough
        }
        val switches = if (shift) bindings.shiftSwitches else bindings.ctrlSwitches
        return if (switches) HardwareAction.Toggle(Shortcut.LANGUAGE) else HardwareAction.PassThrough
    }

    private fun offersSelection(screen: HardwareScreen, index: Int) = screen.composing &&
        screen.mode == MsimeEngine.MODE_CHINESE &&
        !screen.zhuyin &&
        screen.candidates.size > index

    private fun keptHalfWidth(stroke: Stroke): Boolean {
        val typed = stroke.typed() ?: return false
        return typed > '~' ||
            stroke.keyCode == KeyEvent.KEYCODE_NUMPAD_DOT ||
            stroke.keyCode == KeyEvent.KEYCODE_NUMPAD_DIVIDE
    }

    private fun commitFirst(screen: HardwareScreen): HardwareAction =
        if (screen.composing) HardwareAction.CommitThenPass else HardwareAction.PassThrough

    private fun halfWidth(stroke: Stroke, screen: HardwareScreen): HardwareAction {
        if (!screen.composing) return HardwareAction.PassThrough
        val code = stroke.printable()?.takeIf { screen.inQuickMode && it <= '~' }
        return code?.let { HardwareAction.Feed(it, HardwareAction.CommitThenPass) } ?: HardwareAction.CommitThenPass
    }

    private fun shortcut(stroke: Stroke, screen: HardwareScreen, bindings: HardwareBindings): HardwareAction {
        val shortcut = when {
            !stroke.ctrl -> null

            stroke.alt -> Shortcut.LANGUAGE.takeIf {
                bindings.ctrlAltSpaceSwitches && !stroke.shift && stroke.keyCode == KeyEvent.KEYCODE_SPACE
            }

            else -> bindings.chords[KeyChord(stroke.shift, stroke.keyCode)]
        } ?: return HardwareAction.PassThrough
        val chineseOnly = shortcut == Shortcut.CHARACTER_SET
        if (chineseOnly && (screen.direct || screen.mode != MsimeEngine.MODE_CHINESE)) return HardwareAction.PassThrough
        if (stroke.repeat > 0) return HardwareAction.Consume
        if (shortcut == Shortcut.PUNCTUATION && !bindings.punctuationFollows) return HardwareAction.PunctuationLocked
        return HardwareAction.Toggle(shortcut)
    }

    private fun escape(stroke: Stroke, screen: HardwareScreen, bindings: HardwareBindings): HardwareAction = when {
        screen.panelOpen -> HardwareAction.ClosePanel
        screen.composing -> HardwareAction.Cancel
        !stroke.shift && stroke.repeat == 0 && screen.app in bindings.vimApps -> HardwareAction.EscapeToEnglish
        else -> HardwareAction.PassThrough
    }

    private fun takenByScheme(stroke: Stroke, screen: HardwareScreen) = !screen.direct &&
        screen.mode == MsimeEngine.MODE_CHINESE &&
        screen.zhuyin &&
        !(stroke.keyCode == KeyEvent.KEYCODE_ESCAPE && screen.panelOpen)

    private fun schemeKey(stroke: Stroke, screen: HardwareScreen, bindings: HardwareBindings): HardwareAction {
        val idleEscape = stroke.keyCode == KeyEvent.KEYCODE_ESCAPE && !screen.composing
        val typed = stroke.typed()
        val otherwise = when {
            idleEscape -> escape(stroke, screen, bindings)
            typed != null && !screen.composing && screen.widens -> HardwareAction.Keyed(typed)
            else -> HardwareAction.PassThrough
        }
        return HardwareAction.SchemeKey(stroke, otherwise)
    }

    private fun literalPunctuation(stroke: Stroke, screen: HardwareScreen, bindings: HardwareBindings) =
        bindings.punctuationFollows && (stroke.capsLock || screen.mode == MsimeEngine.MODE_ENGLISH)

    private fun idle(stroke: Stroke, screen: HardwareScreen, bindings: HardwareBindings): HardwareAction {
        if (screen.widens && stroke.typed() == ' ') return HardwareAction.Keyed(' ')
        val char = stroke.printable() ?: return HardwareAction.PassThrough
        val asTyped = char.isLetterOrDigit() || literalPunctuation(stroke, screen, bindings)
        val otherwise = when {
            !asTyped -> HardwareAction.Punctuate(char, false)
            screen.widens -> HardwareAction.Keyed(char)
            else -> HardwareAction.PassThrough
        }
        return HardwareAction.Feed(char, otherwise)
    }

    private fun composing(stroke: Stroke, context: HardwareContext, bindings: HardwareBindings): HardwareAction =
        functionKey(stroke, context.screen, bindings)
            ?: stroke.printable()?.let { character(it, stroke, context, bindings) }
            ?: HardwareAction.PassThrough

    private fun functionKey(stroke: Stroke, screen: HardwareScreen, bindings: HardwareBindings): HardwareAction? {
        val japanese = screen.mode == MsimeEngine.MODE_JAPANESE
        return when (stroke.keyCode) {
            KeyEvent.KEYCODE_SPACE -> HardwareAction.CommitHighlighted

            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> enter(stroke, screen, bindings)

            KeyEvent.KEYCODE_DEL -> HardwareAction.Backspace

            KeyEvent.KEYCODE_FORWARD_DEL -> HardwareAction.DeleteForward.takeIf { japanese }

            KeyEvent.KEYCODE_DPAD_LEFT ->
                if (japanese) HardwareAction.MoveCaret(-1) else arrow(-1, bindings)

            KeyEvent.KEYCODE_DPAD_RIGHT ->
                if (japanese) HardwareAction.MoveCaret(1) else arrow(1, bindings)

            KeyEvent.KEYCODE_DPAD_UP -> arrow(-1, bindings)

            KeyEvent.KEYCODE_DPAD_DOWN -> arrow(1, bindings)

            KeyEvent.KEYCODE_TAB -> page(if (stroke.shift) -1 else 1, PagingGroup.TAB, screen, bindings)

            KeyEvent.KEYCODE_PAGE_UP -> page(-1, PagingGroup.PAGE, screen, bindings)

            KeyEvent.KEYCODE_PAGE_DOWN -> page(1, PagingGroup.PAGE, screen, bindings)

            KeyEvent.KEYCODE_F6 -> japaneseForm(JapaneseForm.Hiragana, japanese)

            KeyEvent.KEYCODE_F7 -> japaneseForm(JapaneseForm.Katakana, japanese)

            KeyEvent.KEYCODE_F8 -> japaneseForm(JapaneseForm.HalfWidthKatakana, japanese)

            KeyEvent.KEYCODE_F9 -> japaneseForm(JapaneseForm.FullWidthLetters, japanese)

            else -> null
        }
    }

    private fun japaneseForm(form: JapaneseForm, japanese: Boolean) =
        HardwareAction.CommitJapanese(form).takeIf { japanese }

    private fun arrow(delta: Int, bindings: HardwareBindings) =
        HardwareAction.MoveHighlight(delta).takeIf { bindings.arrows }

    private fun page(delta: Int, group: PagingGroup, screen: HardwareScreen, bindings: HardwareBindings) =
        HardwareAction.Page(delta, group).takeIf { group in bindings.paging && screen.candidates.isNotEmpty() }

    private fun enter(stroke: Stroke, screen: HardwareScreen, bindings: HardwareBindings): HardwareAction {
        val quanpin = stroke.shift &&
            bindings.quanpinOnShiftEnter &&
            screen.mode == MsimeEngine.MODE_CHINESE &&
            screen.shuangpinCodes
        return if (quanpin) HardwareAction.CommitQuanpin else HardwareAction.Enter
    }

    private fun character(
        char: Char,
        stroke: Stroke,
        context: HardwareContext,
        bindings: HardwareBindings
    ): HardwareAction {
        val screen = context.screen
        val ordinary = HardwareAction.Feed(
            char,
            HardwareAction.Punctuate(char, !char.isLetterOrDigit() && literalPunctuation(stroke, screen, bindings))
        )
        if (endsAddress(char, screen)) return HardwareAction.Punctuate(char, false)
        if (char in '1'..'9') return HardwareAction.Feed(char, numbered(char - '1', screen))
        if (char.isLetter()) {
            val group = context.pagedBy
            val paged = group != null && screen.page > 0 && screen.mode == MsimeEngine.MODE_CHINESE
            return if (paged) HardwareAction.FeedPaged(char, group!!, ordinary) else ordinary
        }
        return pagingCharacter(char, context, bindings)
            ?: wordCharacter(char, context, bindings)
            ?: selection(char, screen, bindings)
            ?: ordinary
    }

    private fun endsAddress(char: Char, screen: HardwareScreen) =
        char in screen.addressBreaks && screen.mode == MsimeEngine.MODE_CHINESE && !screen.inQuickMode

    private fun numbered(index: Int, screen: HardwareScreen): HardwareAction {
        val offered = screen.pages.indexOnPage(screen.page, index + 1) != null
        return if (offered) HardwareAction.SelectOnPage(index) else HardwareAction.Consume
    }

    private fun pagingCharacter(char: Char, context: HardwareContext, bindings: HardwareBindings): HardwareAction? {
        val screen = context.screen
        val japanese = screen.mode == MsimeEngine.MODE_JAPANESE
        val (delta, group) = when {
            char == '-' -> -1 to PagingGroup.MINUS_EQUAL
            char == '=' || (japanese && char == '+') -> 1 to PagingGroup.MINUS_EQUAL
            !japanese && char == ',' -> -1 to PagingGroup.COMMA_PERIOD
            !japanese && char == '.' -> 1 to PagingGroup.COMMA_PERIOD
            char == '[' -> -1 to PagingGroup.BRACKETS
            char == ']' -> 1 to PagingGroup.BRACKETS
            else -> return null
        }
        val action = page(delta, group, screen, bindings) ?: return null
        if (!japanese || char != '-') return HardwareAction.Feed(char, action)
        return when {
            screen.page > 0 -> action
            context.minusHeld -> HardwareAction.Consume
            else -> null
        }
    }

    private fun wordCharacter(char: Char, context: HardwareContext, bindings: HardwareBindings): HardwareAction? {
        val screen = context.screen
        val keys = bindings.wordKeys ?: return null
        if (screen.mode != MsimeEngine.MODE_CHINESE || keys.group in bindings.paging) return null
        if (char != keys.first && char != keys.last) return null
        val highlighted = screen.candidates.getOrNull(context.highlight) ?: return null
        if (highlighted.codePoints().noneMatch(Character::isIdeographic)) return null
        return HardwareAction.Feed(char, HardwareAction.SelectEdge(char == keys.last))
    }

    private fun selection(char: Char, screen: HardwareScreen, bindings: HardwareBindings): HardwareAction? {
        if (!bindings.semicolonQuoteSelect) return null
        if (char == ';' && offersSelection(screen, 1)) return HardwareAction.Feed(char, HardwareAction.SelectAt(1))
        if (char != '\'' || !offersSelection(screen, 2)) return null
        if (!screen.fullPinyin) {
            return HardwareAction.Feed(char, HardwareAction.SelectAt(2))
        }
        return HardwareAction.SelectAt(2).takeIf { bindings.quoteSelectsThird }
    }

    private fun Stroke.printable(): Char? = char?.takeIf { it > ' ' && !it.isISOControl() }
}
