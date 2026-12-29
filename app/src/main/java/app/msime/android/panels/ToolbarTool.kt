/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.panels

import app.msime.android.R

enum class ToolbarTool(val id: String, val title: Int) {
    SETTINGS("settings", R.string.tool_settings),
    TRAD("trad", R.string.tool_traditional),
    CLIPBOARD("clipboard", R.string.tool_clipboard),
    EMOJI("emoji", R.string.tool_emoji),
    PHRASES("phrases", R.string.tool_phrases),
    SYMBOLS("symbols", R.string.tool_symbols),
    PUNCT("punct", R.string.tool_punctuation),
    WIDTH("width", R.string.tool_width),
    ONE_HANDED("one_handed", R.string.tool_one_handed),
    DICTIONARY("dictionary", R.string.tool_dictionary),
    HIDE("hide", R.string.tool_hide),
    AI("ai", R.string.tool_ai),
    KEYBOARD("keyboard", R.string.tool_keyboards),
    RESIZE("resize", R.string.tool_resize);

    companion object {
        fun of(id: String): ToolbarTool? = entries.firstOrNull { it.id == id }
    }
}
