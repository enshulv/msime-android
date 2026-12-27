/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.engine

import app.msime.android.core.MsimeEngine

private object PackPhrasesNative {
    @JvmStatic external fun nativeSetPackPhrases(handle: Long, lines: String)
}

fun MsimeEngine.setPackPhrases(lines: String) = withHandle { PackPhrasesNative.nativeSetPackPhrases(it, lines) }
