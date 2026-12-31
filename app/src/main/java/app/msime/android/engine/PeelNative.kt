/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.engine

import app.msime.android.core.MsimeEngine

fun MsimeEngine.beginPeel(): Int = withHandle(PeelNative::begin)

fun MsimeEngine.peel(keys: Int): Boolean = withHandle { PeelNative.peel(it, keys) }

fun MsimeEngine.endPeel() = withHandle(PeelNative::end)

private object PeelNative {
    @JvmStatic external fun begin(handle: Long): Int

    @JvmStatic external fun peel(handle: Long, keys: Int): Boolean

    @JvmStatic external fun end(handle: Long)
}
