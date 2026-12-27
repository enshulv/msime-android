/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import app.msime.android.core.MsimeEngine
import app.msime.android.settings.PunctuationLock
import app.msime.android.settings.SettingsStore

fun typedMark(literalField: Boolean, key: Char, engineMark: (Char) -> String): String =
    if (literalField) key.toString() else engineMark(key)

fun SettingsStore.locksEnglishKeysToChineseMarks(mode: Int): Boolean =
    mode == MsimeEngine.MODE_ENGLISH && PunctuationLock.of(this) == PunctuationLock.CHINESE
