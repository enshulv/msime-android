/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.engine

import app.msime.android.core.MsimeEngine

class PunctuationEdit internal constructor(
    val replaces: String,
    val insert: String,
    val closing: String,
    val movesRight: Boolean
)

private object PunctuationNative {
    @JvmStatic
    external fun nativePunctuationPress(
        handle: Long,
        ch: Char,
        before: String?,
        after: String?,
        capsLock: Boolean,
        nowMs: Long,
        highlight: Int
    ): Array<String>

    @JvmStatic
    external fun nativePunctuationSpace(handle: Long, before: String?, capsLock: Boolean, nowMs: Long): Array<String>?

    @JvmStatic external fun nativePunctuationInterrupt(handle: Long)

    @JvmStatic external fun nativeForgetPunctuationPairs(handle: Long)

    @JvmStatic external fun nativePunctuationDeleted(handle: Long, before: String)

    @JvmStatic external fun nativeResetPunctuation(handle: Long)
}

fun MsimeEngine.pressPunctuation(
    ch: Char,
    before: String?,
    after: String?,
    capsLock: Boolean,
    nowMs: Long,
    highlight: Int = 0
): PunctuationEdit = withHandle {
    punctuationEdit(PunctuationNative.nativePunctuationPress(it, ch, before, after, capsLock, nowMs, highlight))
}

fun MsimeEngine.punctuationSpace(before: String?, capsLock: Boolean, nowMs: Long): PunctuationEdit? = withHandle {
    PunctuationNative.nativePunctuationSpace(it, before, capsLock, nowMs)?.let(::punctuationEdit)
}

fun MsimeEngine.interruptPunctuation() = withHandle { PunctuationNative.nativePunctuationInterrupt(it) }

fun MsimeEngine.forgetPunctuationPairs() = withHandle { PunctuationNative.nativeForgetPunctuationPairs(it) }

fun MsimeEngine.punctuationDeleted(before: String) = withHandle {
    PunctuationNative.nativePunctuationDeleted(it, before)
}

fun MsimeEngine.resetPunctuation() = withHandle { PunctuationNative.nativeResetPunctuation(it) }

private fun punctuationEdit(fields: Array<String>) =
    PunctuationEdit(fields[0], fields[1], fields[2], fields[3].isNotEmpty())
