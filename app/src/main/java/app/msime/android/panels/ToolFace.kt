/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.panels

import android.content.Context
import app.msime.android.R
import app.msime.android.keyboard.OneHanded

data class ToolStates(
    val traditional: Boolean = false,
    val chinesePunctuation: Boolean = true,
    val fullWidth: Boolean = false,
    val oneHanded: OneHanded = OneHanded.OFF
)

sealed interface ToolIcon {
    data class Image(val drawable: Int) : ToolIcon

    data class Glyph(val text: Int) : ToolIcon

    data class Word(val text: Int) : ToolIcon
}

data class ToolFace(val icon: ToolIcon, val state: Int? = null)

fun ToolbarTool.face(states: ToolStates): ToolFace = when (this) {
    ToolbarTool.SETTINGS -> image(R.drawable.ic_settings)

    ToolbarTool.TRAD -> if (states.traditional) {
        glyph(R.string.tool_glyph_traditional, R.string.chrome_traditional_label)
    } else {
        glyph(R.string.tool_glyph_simplified, R.string.chrome_simplified_label)
    }

    ToolbarTool.CLIPBOARD -> image(R.drawable.ic_clipboard)

    ToolbarTool.EMOJI -> image(R.drawable.ic_material_mood)

    ToolbarTool.PHRASES -> ToolFace(ToolIcon.Glyph(R.string.tool_glyph_phrases))

    ToolbarTool.SYMBOLS -> image(R.drawable.ic_tool_symbols)

    ToolbarTool.PUNCT -> if (states.chinesePunctuation) {
        image(R.drawable.ic_tool_punct, R.string.chrome_chinese_punctuation)
    } else {
        image(R.drawable.ic_tool_punct_latin, R.string.chrome_english_punctuation)
    }

    ToolbarTool.WIDTH -> if (states.fullWidth) {
        glyph(R.string.tool_glyph_full_width, R.string.chrome_full_width_on)
    } else {
        glyph(R.string.tool_glyph_half_width, R.string.chrome_half_width_on)
    }

    ToolbarTool.ONE_HANDED -> when (states.oneHanded) {
        OneHanded.OFF -> image(R.drawable.ic_tool_one_handed_off, R.string.tool_state_off)
        OneHanded.LEFT -> image(R.drawable.ic_tool_one_handed, R.string.tool_state_left)
        OneHanded.RIGHT -> image(R.drawable.ic_tool_one_handed, R.string.tool_state_right)
    }

    ToolbarTool.DICTIONARY -> image(R.drawable.ic_tool_dictionary)

    ToolbarTool.HIDE -> image(R.drawable.ic_tool_hide)

    ToolbarTool.AI -> image(R.drawable.ic_tool_ai)

    ToolbarTool.KEYBOARD -> image(R.drawable.ic_tool_keyboard)

    ToolbarTool.RESIZE -> image(R.drawable.ic_tool_resize)
}

fun ToolbarTool.word(states: ToolStates): Int = when (this) {
    ToolbarTool.TRAD -> if (states.traditional) R.string.chrome_traditional_label else R.string.chrome_simplified_label
    ToolbarTool.PUNCT, ToolbarTool.WIDTH -> checkNotNull(face(states).state)
    else -> title
}

fun ToolbarTool.spoken(context: Context, states: ToolStates): String {
    val name = context.getString(title)
    val state = face(states).state ?: return name
    return context.getString(R.string.menu_spoken, name, context.getString(state))
}

private fun image(drawable: Int, state: Int? = null) = ToolFace(ToolIcon.Image(drawable), state)

private fun glyph(text: Int, state: Int) = ToolFace(ToolIcon.Glyph(text), state)
