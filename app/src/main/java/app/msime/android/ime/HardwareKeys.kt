/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import app.msime.android.core.MsimeEngine

data class Stroke(
    val keyCode: Int,
    val char: Char? = null,
    val shift: Boolean = false,
    val ctrl: Boolean = false,
    val alt: Boolean = false,
    val meta: Boolean = false,
    val capsLock: Boolean = false,
    val repeat: Int = 0
) {
    fun typed(): Char? = char?.takeIf { !it.isISOControl() }
}

data class HardwareScreen(
    val ready: Boolean = true,
    val direct: Boolean = false,
    val mode: Int = MsimeEngine.MODE_CHINESE,
    val scheme: Int = MsimeEngine.SCHEME_QUANPIN,
    val composing: Boolean = false,
    val raw: String = "",
    val candidates: List<String> = emptyList(),
    val pageSize: Int = 1,
    val page: Int = 0,
    val panelOpen: Boolean = false,
    val app: String? = null,
    val numeric: Boolean = false,
    val fullWidth: Boolean = false,
    val inQuickMode: Boolean = false
) {
    val widens: Boolean
        get() = fullWidth && mode != MsimeEngine.MODE_ENGLISH
}

data class HardwareContext(val screen: HardwareScreen, val highlight: Int = 0, val minusHeld: Boolean = false)

enum class PagingGroup { MINUS_EQUAL, COMMA_PERIOD, BRACKETS, TAB, PAGE }

enum class Shortcut { LANGUAGE, JAPANESE, FULL_WIDTH, PUNCTUATION, CHARACTER_SET, ENGLISH_CANDIDATES }

enum class JapaneseForm { HIRAGANA, KATAKANA, HALF_KATAKANA, FULL_LATIN }

sealed interface HardwareAction {
    data object PassThrough : HardwareAction

    data object Consume : HardwareAction

    data class Feed(val char: Char, val otherwise: HardwareAction) : HardwareAction

    data class Keyed(val char: Char) : HardwareAction

    data object CommitThenPass : HardwareAction

    data class Punctuate(val char: Char, val literal: Boolean) : HardwareAction

    data class SelectOnPage(val index: Int) : HardwareAction

    data class SelectAt(val index: Int) : HardwareAction

    data class SelectEdge(val last: Boolean) : HardwareAction

    data object CommitHighlighted : HardwareAction

    data object CommitRaw : HardwareAction

    data object CommitQuanpin : HardwareAction

    data class CommitJapanese(val form: JapaneseForm) : HardwareAction

    data object Backspace : HardwareAction

    data object DeleteForward : HardwareAction

    data object Cancel : HardwareAction

    data object ClosePanel : HardwareAction

    data object EscapeToEnglish : HardwareAction

    data class Page(val delta: Int, val group: PagingGroup) : HardwareAction

    data class MoveHighlight(val delta: Int) : HardwareAction

    data class MoveCaret(val delta: Int) : HardwareAction

    data class Toggle(val shortcut: Shortcut) : HardwareAction

    data object PunctuationLocked : HardwareAction
}
