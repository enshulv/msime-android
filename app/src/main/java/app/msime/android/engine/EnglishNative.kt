/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.engine

import app.msime.android.core.MsimeEngine

object EnglishNative {
    @JvmStatic external fun finishComposition(handle: Long, highlight: Int): String

    @JvmStatic external fun enter(handle: Long): String
}

fun MsimeEngine.finishComposition(highlight: Int = 0): String =
    withHandle { EnglishNative.finishComposition(it, highlight) }

fun MsimeEngine.enter(): String = withHandle(EnglishNative::enter)
