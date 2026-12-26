/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

private const val ASCII_TO_FULL_WIDTH = 0xFEE0

private val CHINESE_FACES = mapOf(
    ',' to "，", '.' to "。", '?' to "？", '!' to "！", ';' to "；", ':' to "：",
    '"' to "“", '\'' to "‘", '\\' to "、",
    '(' to "（", ')' to "）", '[' to "【", ']' to "】", '<' to "《", '>' to "》"
)

sealed interface SwipeOutput {
    data object Nothing : SwipeOutput
    data class Punctuation(val ascii: Char) : SwipeOutput
    data class Literal(val text: String) : SwipeOutput
}

class SwipeTable(symbols: Map<String, String>) {
    val entries: Map<String, String> = symbols.filter { (letter, symbol) ->
        letter.length == 1 && letter[0] in 'a'..'z' && (symbol.isEmpty() || accepts(symbol))
    }

    fun with(letter: String, symbol: String?): SwipeTable =
        SwipeTable(if (symbol == null) entries - letter else entries + (letter to symbol))

    fun face(letter: String, factory: String, chinesePunctuation: Boolean): String {
        val symbol = entries[letter] ?: return factory
        return chineseMark(symbol, chinesePunctuation)?.let(CHINESE_FACES::get) ?: symbol
    }

    fun output(letter: String, factory: String, chinesePunctuation: Boolean, fullWidth: Boolean): SwipeOutput {
        val symbol = entries[letter]
        val mark = symbol?.let { chineseMark(it, chinesePunctuation) }
        val text = when {
            symbol == null -> factory
            fullWidth -> fullWidth(symbol)
            else -> symbol
        }
        return when {
            mark != null -> SwipeOutput.Punctuation(mark)
            text.isEmpty() -> SwipeOutput.Nothing
            else -> SwipeOutput.Literal(text)
        }
    }

    private fun chineseMark(symbol: String, chinesePunctuation: Boolean): Char? =
        symbol.singleOrNull()?.takeIf { chinesePunctuation && it in CHINESE_FACES }

    private fun fullWidth(symbol: String): String {
        val ascii = symbol.singleOrNull()?.takeIf { it in '!'..'~' } ?: return symbol
        return (ascii + ASCII_TO_FULL_WIDTH).toString()
    }

    companion object {
        fun accepts(symbol: String): Boolean {
            if (symbol.isEmpty() || symbol.codePointCount(0, symbol.length) != 1) return false
            val point = symbol.codePointAt(0)
            return !Character.isWhitespace(point) && !Character.isSpaceChar(point) &&
                !Character.isISOControl(point) && point !in Char.MIN_SURROGATE.code..Char.MAX_SURROGATE.code
        }
    }
}
