/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

fun typedMark(literalField: Boolean, key: Char, engineMark: (Char) -> String): String =
    if (literalField) key.toString() else engineMark(key)
