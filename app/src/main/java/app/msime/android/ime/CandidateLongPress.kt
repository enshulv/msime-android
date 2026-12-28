/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.content.Context
import android.widget.Toast
import app.msime.android.R
import app.msime.android.core.MsimeEngine
import app.msime.android.engine.candidateActions
import app.msime.android.engine.fixCandidate
import app.msime.android.engine.fixedPosition
import app.msime.android.keyboard.KeyPopup
import app.msime.android.privacy.PrivacyGate

private const val MENU_COLUMNS = 2

class CandidateLongPress(
    private val context: Context,
    private val popup: () -> KeyPopup?,
    private val privacy: PrivacyGate,
    private val translation: TranslationFeature,
    editing: Editing
) {
    class Editing(val engine: () -> MsimeEngine, val refresh: () -> Unit)

    private val words = CandidateMenu(
        CandidateMenu.Actions(
            capabilities = { editing.engine().candidateActions(it) },
            fixedPosition = { editing.engine().fixedPosition(it) },
            fix = { permit, text, position ->
                if (!editing.engine().fixCandidate(permit, text, position)) {
                    toast(context.getString(R.string.candidate_not_fixed))
                }
                editing.refresh()
            },
            delete = { permit, it ->
                val deleted = editing.engine().deleteCandidate(permit, it)
                toast(
                    if (deleted) {
                        context.getString(R.string.candidate_deleted, it)
                    } else {
                        context.getString(R.string.candidate_delete_failed)
                    }
                )
                editing.refresh()
            }
        ),
        context::getString
    )

    fun show(index: Int, text: String, screenX: Int, screenY: Int) {
        popup()?.showMenuAt(screenX, screenY, items(index, text), MENU_COLUMNS)
    }

    fun items(index: Int, text: String): List<KeyPopup.MenuItem> {
        if (translation.choosingSense) return emptyList()
        val held = translation.candidate(index)?.takeIf { it.text == text } ?: return emptyList()
        return words.items(index, text, privacy.permit()).map { item ->
            KeyPopup.MenuItem(item.label) { if (translation.candidate(index)?.text == held.text) item.action() }
        }
    }

    private fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
}
