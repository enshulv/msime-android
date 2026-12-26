/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import app.msime.android.keyboard.KeyPopup
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore

class CandidateMenu(private val actions: Actions, private val settings: SettingsStore) {
    class Actions(
        val chinese: () -> Boolean,
        val pin: (String) -> Unit,
        val delete: (String) -> Unit,
        val copy: (String) -> Unit,
        val selectHan: (Int, Boolean) -> Unit
    )

    fun items(index: Int, text: String, sensitive: Boolean): ArrayList<KeyPopup.MenuItem> {
        val items = ArrayList<KeyPopup.MenuItem>()
        if (!sensitive) {
            items.add(KeyPopup.MenuItem("置顶该候选") { actions.pin(text) })
            items.add(KeyPopup.MenuItem("从用户词库删除") { actions.delete(text) })
        }
        if (offersCharacters(text)) {
            items.add(KeyPopup.MenuItem("上屏首字") { actions.selectHan(index, false) })
            items.add(KeyPopup.MenuItem("上屏末字") { actions.selectHan(index, true) })
        }
        items.add(KeyPopup.MenuItem("复制") { actions.copy(text) })
        return items
    }

    private fun offersCharacters(text: String) = actions.chinese() &&
        settings.getBool(SettingKeys.InputWordToCharacter.STORAGE, SettingKeys.InputWordToCharacter.DEFAULT) &&
        text.codePoints().filter(Character::isIdeographic).count() >= 2
}
