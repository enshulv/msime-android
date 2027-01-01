/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

internal object PanelBottomRow {
    fun from(row: List<KeyboardLayouts.Key>, back: String): List<KeyboardLayouts.Key>? {
        if (row.none(::leadsAway) || row.any { it.action == KeyAction.ModeLetters }) return null
        val deletes = row.any { it.action == KeyAction.Delete }
        return searchable(commaFirst(row)).map { key ->
            when {
                leadsAway(key) -> KeyboardLayouts.Key.fn(back, KeyAction.ModeLetters, key.weight)

                key.action == KeyAction.NumberGrid || (key.action == KeyAction.Language && deletes) -> lock(key)

                key.action == KeyAction.Language ->
                    KeyboardLayouts.Key.icon("delete", KeyAction.Delete, key.weight, true)

                else -> key
            }
        }
    }

    private fun commaFirst(row: List<KeyboardLayouts.Key>): List<KeyboardLayouts.Key> {
        val comma = row.indexOfFirst { it.action == KeyAction.Punctuation(',') }
        if (comma < 1 || row[comma - 1].action != KeyAction.Language) return row
        return row.toMutableList().also { it.add(comma - 1, it.removeAt(comma)) }
    }

    private fun searchable(row: List<KeyboardLayouts.Key>): List<KeyboardLayouts.Key> {
        val spare = row.firstOrNull { it.action == KeyAction.Punctuation(',') }
        if (spare != null) return row.map { if (it === spare) search(it.weight) else it }
        return row.flatMap { key ->
            if (key.action != KeyAction.Space) return@flatMap listOf(key)
            val share = key.weight * SEARCH_SHARE
            listOf(
                search(share),
                KeyboardLayouts.Key(key.label, key.subLabel, key.action, key.weight - share, key.function, key.icon)
            )
        }
    }

    private const val SEARCH_SHARE = 0.4f

    private fun search(weight: Float) = KeyboardLayouts.Key.icon("search", KeyAction.PanelSearch, weight, true)

    private fun leadsAway(key: KeyboardLayouts.Key) =
        key.action == KeyAction.Symbols || key.action == KeyAction.NumberPage

    private fun lock(key: KeyboardLayouts.Key) = KeyboardLayouts.Key.fn("", KeyAction.SymbolLock, key.weight)
}
