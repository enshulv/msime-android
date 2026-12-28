/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

data class KeySpelling(
    val composing: Boolean = false,
    val chinese: Boolean = false,
    val separates: Boolean = false,
    val confirms: Boolean = false
)
