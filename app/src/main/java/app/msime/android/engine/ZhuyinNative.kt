/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.engine

import app.msime.android.core.MsimeEngine

enum class ZhuyinKeyKind {
    CHAR,
    SPACE,
    ENTER,
    BACKSPACE,
    ESCAPE,
    TAB,
    UP,
    DOWN,
    LEFT,
    RIGHT,
    HOME,
    END,
    DELETE,
    INSERT,
    PAGE_UP,
    PAGE_DOWN,
    NUMPAD,
    OTHER
}

enum class ZhuyinOutcome {
    PASS,
    HANDLED,
    OPEN_LIST,
    CLOSE_LIST,
    SELECT_HIGHLIGHTED,
    SELECT_ON_PAGE,
    HIGHLIGHT_PREVIOUS,
    HIGHLIGHT_NEXT,
    PREVIOUS_PAGE,
    NEXT_PAGE
}

class ZhuyinKey internal constructor(val outcome: ZhuyinOutcome, val ordinal: Int, val commit: String)

object ZhuyinNative {
    @JvmStatic external fun nativeZhuyinActive(handle: Long): Boolean

    @JvmStatic
    external fun nativeZhuyinKey(handle: Long, kind: Int, ch: Char, modifiers: Int, listOpen: Boolean): Array<String>
}

fun MsimeEngine.zhuyinActive(): Boolean = withHandle { ZhuyinNative.nativeZhuyinActive(it) }

fun MsimeEngine.zhuyinKey(kind: ZhuyinKeyKind, ch: Char, modifiers: Int, listOpen: Boolean): ZhuyinKey = withHandle {
    val fields = ZhuyinNative.nativeZhuyinKey(it, kind.ordinal, ch, modifiers, listOpen)
    ZhuyinKey(ZhuyinOutcome.entries[fields[0].toInt()], fields[1].toInt(), fields[2])
}
