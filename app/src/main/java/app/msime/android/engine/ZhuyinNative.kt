/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.engine

import app.msime.android.core.MsimeEngine

class ZhuyinKey internal constructor(val outcome: ZhuyinOutcome, val ordinal: Int, val commit: String)

private object ZhuyinNative {
    @JvmStatic external fun nativeZhuyinActive(handle: Long): Boolean

    @JvmStatic
    external fun nativeZhuyinKey(handle: Long, kind: Int, ch: Char, modifiers: Int, listOpen: Boolean): Array<String>
}

fun MsimeEngine.zhuyinActive(): Boolean = withHandle { ZhuyinNative.nativeZhuyinActive(it) }

fun MsimeEngine.zhuyinKey(kind: ZhuyinKeyKind, ch: Char, modifiers: Int, listOpen: Boolean): ZhuyinKey = withHandle {
    val fields = ZhuyinNative.nativeZhuyinKey(it, kind.code, ch, modifiers, listOpen)
    ZhuyinKey(outcomeOf(fields[0].toInt()), fields[1].toInt(), fields[2])
}

private fun outcomeOf(code: Int): ZhuyinOutcome = ZhuyinOutcome.entries.first { it.code == code }
