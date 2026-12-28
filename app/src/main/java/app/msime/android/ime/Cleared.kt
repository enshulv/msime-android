/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

sealed interface Cleared {
    fun following(earlier: Cleared?): Cleared = this

    class Text(val before: String, val selected: String, val following: String, val spelling: Spelling? = null) :
        Cleared {
        override fun following(earlier: Cleared?): Cleared = Text(before, selected, following, earlier as? Spelling)
    }

    class Spelling(val picked: String, val keys: String) : Cleared
}

class Wiped(val emptied: Boolean, val removed: Cleared?)
