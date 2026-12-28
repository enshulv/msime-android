/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.engine

import app.msime.android.core.MsimeEngine

private object LeaveNative {
    init {
        System.loadLibrary("msime")
    }

    @JvmStatic external fun leave(handle: Long, departure: Int, highlight: Int): Array<String>

    @JvmStatic external fun picked(handle: Long): String

    @JvmStatic external fun discard(handle: Long)

    @JvmStatic external fun typedCapitals(handle: Long): Boolean
}

class Left internal constructor(val text: String, val dropsShown: Boolean, val passesKey: Boolean, val spelled: String)

fun MsimeEngine.pickedText(): String = withHandle(LeaveNative::picked)

fun MsimeEngine.typedCapitals(): Boolean = withHandle(LeaveNative::typedCapitals)

fun MsimeEngine.discardComposition() = withHandle(LeaveNative::discard)

fun MsimeEngine.leave(departure: Departure, highlight: Int = 0): Left = withHandle {
    val (text, dropsShown, passesKey, spelled) = LeaveNative.leave(it, departure.code, highlight)
    Left(text, dropsShown.isNotEmpty(), passesKey.isNotEmpty(), spelled)
}
