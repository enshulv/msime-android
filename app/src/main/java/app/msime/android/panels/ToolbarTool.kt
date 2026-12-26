/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.panels

import app.msime.android.R

enum class ToolbarTool(val id: String, val title: Int, val icon: Int) {
    SETTINGS("settings", R.string.tool_settings, R.drawable.ic_settings),
    TRAD("trad", R.string.tool_traditional, R.drawable.ic_translate),
    CLIPBOARD("clipboard", R.string.tool_clipboard, R.drawable.ic_clipboard),
    EMOJI("emoji", R.string.tool_emoji, R.drawable.ic_material_mood),
    SYMBOLS("symbols", R.string.tool_symbols, R.drawable.ic_tool_symbols),
    PUNCT("punct", R.string.tool_punctuation, R.drawable.ic_tool_punct),
    WIDTH("width", R.string.tool_width, R.drawable.ic_tool_width),
    ONE_HANDED("one_handed", R.string.tool_one_handed, R.drawable.ic_tool_one_handed),
    DICTIONARY("dictionary", R.string.tool_dictionary, R.drawable.ic_tool_dictionary),
    HIDE("hide", R.string.tool_hide, R.drawable.ic_tool_hide),
    AI("ai", R.string.tool_ai, R.drawable.ic_tool_ai);

    companion object {
        fun of(id: String): ToolbarTool? = entries.firstOrNull { it.id == id }
    }
}
