/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.data

import android.graphics.Paint

object GlyphFilter {
    private const val ZERO_WIDTH_JOINER = 0x200D
    private const val EMOJI_PRESENTATION_SELECTOR = 0xFE0F
    private const val ENCLOSING_KEYCAP = 0x20E3
    private const val FIRST_PICTOGRAPH = 0x1F000
    private const val KEYCAP_BASES = "0123456789#*"

    private val paint by lazy { Paint() }

    internal val deviceGlyphs: (String) -> Boolean = { paint.hasGlyph(it) }

    internal var glyphs = deviceGlyphs

    @JvmStatic
    fun displayable(text: String): Boolean = displayable(text, glyphs)

    internal fun displayable(text: String, hasGlyph: (String) -> Boolean): Boolean {
        val points = text.codePoints().toArray()
        if (isEmojiSequence(points)) return hasGlyph(text)
        val visible = points.filter(::isVisible)
        return visible.isNotEmpty() && visible.all { hasGlyph(String(Character.toChars(it))) }
    }

    private fun isEmojiSequence(points: IntArray): Boolean = points.any(::marksEmoji) && points.none(::isPlainAscii)

    private fun marksEmoji(point: Int): Boolean = point >= FIRST_PICTOGRAPH ||
        point == ZERO_WIDTH_JOINER ||
        point == EMOJI_PRESENTATION_SELECTOR ||
        point == ENCLOSING_KEYCAP

    private fun isPlainAscii(point: Int): Boolean = point < 0x80 && point.toChar() !in KEYCAP_BASES

    private fun isVisible(point: Int): Boolean {
        if (Character.isWhitespace(point) || Character.isSpaceChar(point)) return false
        return when (Character.getType(point).toByte()) {
            Character.NON_SPACING_MARK, Character.ENCLOSING_MARK, Character.FORMAT -> false
            else -> true
        }
    }
}
