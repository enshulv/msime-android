/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.view.View
import app.msime.android.R
import app.msime.android.core.MsimeEngine
import app.msime.android.engine.appendsCharacters
import app.msime.android.engine.offersSingleCharacters
import app.msime.android.engine.showsSingleCharacters
import app.msime.android.keyboard.ExpandedCandidateView

class SingleCharacterToggle(private val engine: () -> MsimeEngine, private val input: InputController) :
    KeyboardFeature {
    private var expanded: ExpandedCandidateView? = null

    override fun attached(root: View) {
        val grid: ExpandedCandidateView = root.findViewById(R.id.expanded_container)
        grid.onSingleCharacters = input::showSingleCharacters
        expanded = grid
    }

    override fun viewUpdated() {
        val grid = expanded ?: return
        val composing = engine().composing()
        val open = grid.visibility == View.VISIBLE
        if (composing && engine().appendsCharacters() != open) {
            input.appendCharacters(open)
            return
        }
        val shown = composing && engine().showsSingleCharacters()
        if (grid.visibility != View.VISIBLE) {
            grid.singleCharacters = null
            if (shown) input.showSingleCharacters(false)
            return
        }
        grid.singleCharacters = if (composing && engine().offersSingleCharacters()) shown else null
    }
}
