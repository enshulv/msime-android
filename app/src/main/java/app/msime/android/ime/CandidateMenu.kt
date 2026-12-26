/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import app.msime.android.R
import app.msime.android.engine.CandidateActions
import app.msime.android.keyboard.KeyPopup
import app.msime.android.privacy.RecordPermit
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.read

class CandidateMenu(
    private val actions: Actions,
    private val settings: SettingsStore,
    private val label: (Int) -> String
) {
    class Actions(
        val chinese: () -> Boolean,
        val capabilities: (Int) -> CandidateActions,
        val fixedPosition: (Int) -> Int,
        val fix: (RecordPermit, String, Int) -> Unit,
        val pin: (RecordPermit, String) -> Unit,
        val delete: (RecordPermit, String) -> Unit,
        val copy: (String) -> Unit,
        val selectHan: (Int, Boolean) -> Unit
    )

    fun items(index: Int, text: String, permit: RecordPermit?): ArrayList<KeyPopup.MenuItem> {
        val items = ArrayList<KeyPopup.MenuItem>()
        if (permit != null) addAdjustments(permit, items, index, text)
        if (offersCharacters(text)) {
            items.add(entry(R.string.candidate_first_character) { actions.selectHan(index, false) })
            items.add(entry(R.string.candidate_last_character) { actions.selectHan(index, true) })
        }
        items.add(copy(text))
        return items
    }

    private fun addAdjustments(permit: RecordPermit, items: MutableList<KeyPopup.MenuItem>, index: Int, text: String) {
        val offered = actions.capabilities(index)
        if (offered.pin) items.add(entry(R.string.candidate_pin) { actions.pin(permit, text) })
        if (offered.fix) items.add(places(permit, index, text))
        if (offered.delete) items.add(entry(R.string.candidate_delete) { actions.delete(permit, text) })
        if (offered.forget) items.add(entry(R.string.candidate_forget) { actions.delete(permit, text) })
    }

    private fun places(permit: RecordPermit, index: Int, text: String): KeyPopup.MenuItem {
        val current = actions.fixedPosition(index)
        val choices = PLACES.map { place -> KeyPopup.MenuItem(place.toString()) { actions.fix(permit, text, place) } }
        if (current == 0) return KeyPopup.MenuItem(label(R.string.candidate_fix), choices) {}
        val release = entry(R.string.candidate_unfix) { actions.fix(permit, text, 0) }
        return KeyPopup.MenuItem(label(R.string.candidate_fixed_at).format(current), choices + release) {}
    }

    fun copy(text: String): KeyPopup.MenuItem = entry(R.string.candidate_copy) { actions.copy(text) }

    private fun entry(name: Int, action: () -> Unit) = KeyPopup.MenuItem(label(name), action)

    private fun offersCharacters(text: String) = actions.chinese() &&
        settings.read(SettingKeys.InputWordToCharacter) &&
        text.codePoints().filter(Character::isIdeographic).count() >= 2

    private companion object {
        val PLACES = 1..5
    }
}
