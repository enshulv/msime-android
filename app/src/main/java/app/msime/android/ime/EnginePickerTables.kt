/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import app.msime.android.core.MsimeEngine

class EnginePickerTables(private val engine: () -> MsimeEngine) : PickerTables {
    override fun emojiCategories(): List<String> = engine().let { current ->
        List(current.emojiCategoryCount()) { current.emojiCategoryName(it) }
    }

    override fun emoji(category: Int): List<String> = texts(engine().queryEmojiCategory(category, EVERY_ENTRY))

    override fun kaomoji(): List<String> = texts(engine().queryKaomoji("", EVERY_ENTRY))

    override fun symbolGroups(): List<String> = engine().let { current ->
        List(current.symbolGroupCount()) { current.symbolGroupName(it) }
    }

    override fun symbols(group: Int): List<String> = engine().symbolGroupItems(group).toList()

    private fun texts(entries: Array<String>): List<String> = entries.map { it.substringBefore('\u001f') }

    private companion object {
        const val EVERY_ENTRY = 10_000
    }
}
