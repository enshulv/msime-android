/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

class Composer(val composing: () -> Boolean, val finish: () -> String) {
    fun drain(): String = if (composing()) finish() else ""
}
