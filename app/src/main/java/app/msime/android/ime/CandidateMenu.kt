/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import app.msime.android.R
import app.msime.android.engine.CandidateActions
import app.msime.android.keyboard.KeyPopup
import app.msime.android.privacy.RecordPermit

class CandidateMenu(private val actions: Actions, private val label: (Int) -> String) {
    class Actions(
        val capabilities: (Int) -> CandidateActions,
        val fixedPosition: (Int) -> Int,
        val fix: (RecordPermit, String, Int) -> Unit,
        val delete: (RecordPermit, String) -> Unit
    )

    fun items(index: Int, text: String, permit: RecordPermit?): List<KeyPopup.MenuItem> {
        if (permit == null) return emptyList()
        val offered = actions.capabilities(index)
        return listOfNotNull(
            if (offered.fix) place(permit, index, text) else null,
            if (offered.delete) entry(R.string.candidate_delete) { actions.delete(permit, text) } else null
        )
    }

    private fun place(permit: RecordPermit, index: Int, text: String): KeyPopup.MenuItem =
        when (actions.fixedPosition(index)) {
            UNFIXED -> entry(R.string.candidate_fix_first) { actions.fix(permit, text, FIRST) }
            FIRST -> entry(R.string.candidate_unfix_first) { actions.fix(permit, text, UNFIXED) }
            else -> entry(R.string.candidate_unfix) { actions.fix(permit, text, UNFIXED) }
        }

    private fun entry(name: Int, action: () -> Unit) = KeyPopup.MenuItem(label(name), action)

    private companion object {
        const val UNFIXED = 0
        const val FIRST = 1
    }
}
