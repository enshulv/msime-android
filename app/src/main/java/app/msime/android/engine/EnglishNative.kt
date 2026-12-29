/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.engine

import app.msime.android.core.MsimeEngine

private object EnglishNative {
    @JvmStatic external fun loadPhrases(handle: Long, path: String?): Boolean
}

fun MsimeEngine.loadEnglishPhrases(path: String?): Boolean =
    withHandle { EnglishNative.loadPhrases(it, path) }.also { listChanged() }
