/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import app.msime.android.core.MsimeEngine
import app.msime.android.engine.JapaneseForm
import app.msime.android.engine.PagingGroup
import app.msime.android.keyboard.CandidatePages

data class Stroke(
    val keyCode: Int,
    val char: Char? = null,
    val shift: Boolean = false,
    val ctrl: Boolean = false,
    val alt: Boolean = false,
    val meta: Boolean = false,
    val capsLock: Boolean = false,
    val repeat: Int = 0,
    val scanCode: Int = 0
) {
    fun typed(): Char? = char?.takeIf { !it.isISOControl() }
}

data class HardwareScreen(
    val ready: Boolean = true,
    val direct: Boolean = false,
    val mode: Int = MsimeEngine.MODE_CHINESE,
    val shuangpinCodes: Boolean,
    val fullPinyin: Boolean,
    val composing: Boolean = false,
    val raw: String = "",
    val candidates: List<String> = emptyList(),
    val pageSize: Int = 1,
    val page: Int = 0,
    val panelOpen: Boolean = false,
    val app: String? = null,
    val listOpen: Boolean = false,
    val zhuyin: Boolean = false,
    val jis: Boolean = false,
    val numeric: Boolean = false,
    val fullWidth: Boolean = false,
    val inQuickMode: Boolean = false,
    val addressBreaks: String = "",
    val split: CandidatePages? = null
) {
    val pages: CandidatePages
        get() = split ?: CandidatePages.uniform(candidates.size, pageSize, if (zhuyin) 1 else 0)

    val widens: Boolean
        get() = fullWidth && mode != MsimeEngine.MODE_ENGLISH
}

data class HardwareContext(
    val screen: HardwareScreen,
    val highlight: Int = 0,
    val pagedBy: PagingGroup? = null,
    val minusHeld: Boolean = false
)

enum class Shortcut { LANGUAGE, JAPANESE, FULL_WIDTH, PUNCTUATION, CHARACTER_SET, ENGLISH_CANDIDATES }

sealed interface HardwareAction {
    data object PassThrough : HardwareAction

    data class SchemeKey(val stroke: Stroke, val otherwise: HardwareAction) : HardwareAction

    data object OpenList : HardwareAction

    data object CloseList : HardwareAction

    data class SelectListed(val index: Int) : HardwareAction

    data class SelectNumbered(val ordinal: Int) : HardwareAction

    data object Consume : HardwareAction

    data class Kana(val char: Char) : HardwareAction

    data class Feed(val char: Char, val otherwise: HardwareAction) : HardwareAction

    data class FeedPaged(val char: Char, val group: PagingGroup, val otherwise: HardwareAction) : HardwareAction

    data class Keyed(val char: Char) : HardwareAction

    data object CommitThenPass : HardwareAction

    data class Punctuate(val char: Char, val literal: Boolean) : HardwareAction

    data class SelectOnPage(val index: Int) : HardwareAction

    data class SelectAt(val index: Int) : HardwareAction

    data class SelectEdge(val last: Boolean) : HardwareAction

    data object CommitHighlighted : HardwareAction

    data object Enter : HardwareAction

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
