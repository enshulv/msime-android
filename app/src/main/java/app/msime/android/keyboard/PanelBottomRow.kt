/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

internal object PanelBottomRow {
    fun from(row: List<KeyboardLayouts.Key>, back: String): List<KeyboardLayouts.Key>? {
        if (row.none(::leadsAway)) return null
        val deletes = row.any { it.action == KeyAction.Delete }
        return row.map { key ->
            when {
                leadsAway(key) -> KeyboardLayouts.Key.fn(back, KeyAction.ModeLetters, key.weight)

                key.action == KeyAction.NumberGrid || (key.action == KeyAction.Language && deletes) -> lock(key)

                key.action == KeyAction.Language ->
                    KeyboardLayouts.Key.icon("delete", KeyAction.Delete, key.weight, true)

                else -> key
            }
        }
    }

    private fun leadsAway(key: KeyboardLayouts.Key) =
        key.action == KeyAction.Symbols || key.action == KeyAction.NumberPage

    private fun lock(key: KeyboardLayouts.Key) = KeyboardLayouts.Key.fn("", KeyAction.SymbolLock, key.weight)
}
