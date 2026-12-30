/*
 * SPDX-License-Identifier: GPL-3.0-only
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

class Recovered(val unconfirmed: Cleared.Text?)

class Wiped(val spelling: Cleared.Spelling?, val sweep: ClearSweep?)
