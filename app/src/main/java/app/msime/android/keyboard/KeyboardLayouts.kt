/*
 * SPDX-License-Identifier: LGPL-2.1-or-later AND GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2021-2026 Fcitx5 for Android Contributors
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 * Long-press alternate key presets adapted from fcitx5-android PopupPreset.kt.
 */
package app.msime.android.keyboard

import java.util.Locale

object KeyboardLayouts {
    const val ACTION_TAP = 0
    const val ACTION_LONG_PRESS = 1
    const val ACTION_SWIPE_UP = 2
    const val ACTION_SWIPE_LEFT = 3
    const val ACTION_SWIPE_RIGHT = 4
    const val ACTION_SWIPE_DOWN = 5

    fun isSpaceTap(action: KeyAction, gesture: Int): Boolean =
        gesture == ACTION_TAP && (action == KeyAction.Space || action == KeyAction.Digit('0'))

    fun isMarkTap(action: KeyAction, gesture: Int): Boolean =
        gesture == ACTION_TAP && (action is KeyAction.Punctuation || action == KeyAction.Digit('1'))

    class Key(
        @JvmField val label: String,
        @JvmField val subLabel: String,
        @JvmField val action: KeyAction,
        @JvmField val weight: Float,
        @JvmField val function: Boolean,
        @JvmField val icon: String = "",
        @JvmField val alternates: List<String> = emptyList()
    ) {
        constructor(label: String, action: KeyAction) : this(label, "", action, 1f, false, "")

        constructor(label: String, subLabel: String, action: KeyAction) : this(label, subLabel, action, 1f, false, "")

        constructor(label: String, action: KeyAction, weight: Float, function: Boolean) :
            this(label, "", action, weight, function, "")

        companion object {
            fun fn(label: String, action: KeyAction, weight: Float): Key = Key(label, "", action, weight, true, "")

            fun icon(icon: String, action: KeyAction, weight: Float, function: Boolean): Key =
                Key("", "", action, weight, function, icon)
        }
    }

    fun qwerty(): List<List<Key>> {
        val rows = ArrayList<List<Key>>()
        val digits = arrayOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")
        val top = arrayOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p")
        val row1 = ArrayList<Key>()
        for (i in top.indices) {
            row1.add(Key(top[i], digits[i], KeyAction.Letter(top[i].single()), 1f, false, ""))
        }
        rows.add(row1)

        val mid = arrayOf("a", "s", "d", "f", "g", "h", "j", "k", "l")
        val midHints = arrayOf("@", "#", "$", "-", "&", "*", "+", "(", ")")
        val row2 = ArrayList<Key>()
        for (i in mid.indices) {
            row2.add(Key(mid[i], midHints[i], KeyAction.Letter(mid[i].single()), 1f, false, ""))
        }
        rows.add(row2)

        val low = arrayOf("z", "x", "c", "v", "b", "n", "m")
        val lowHints = arrayOf("`", "\"", "\\", ":", ";", "!", "?")
        val row3 = ArrayList<Key>()
        row3.add(Key.icon("shift", KeyAction.Shift, 55f / 35f, true))
        for (i in low.indices) {
            row3.add(Key(low[i], lowHints[i], KeyAction.Letter(low[i].single()), 1f, false, ""))
        }
        row3.add(Key.icon("delete", KeyAction.Delete, 55f / 35f, true))
        rows.add(row3)

        rows.add(bottomRow())
        return rows
    }

    fun qwertySemicolon(): List<List<Key>> = qwerty().mapIndexed { index, row ->
        if (index == 1) row + Key(";", KeyAction.Punctuation(';')) else row
    }

    fun romaji(): List<List<Key>> = qwerty().mapIndexed { index, row ->
        if (index == 1) row + Key("ー", KeyAction.Kana('-', '\'')) else row.map(::japaneseMark)
    }

    fun jis(): List<List<Key>> {
        val shift = Key.icon("shift", KeyAction.Shift, 1f, true)
        val delete = Key.icon("delete", KeyAction.Delete, 1f, true)
        val function = romaji().last()
        return listOf(
            kanaKeys(2..13),
            kanaKeys(16..27),
            kanaKeys(30..40) + kanaKeys(43..43),
            listOf(shift) + kanaKeys(44..53) + delete,
            function
        )
    }

    private fun kanaKeys(scanCodes: IntRange): List<Key> = scanCodes.map { code ->
        val plain = checkNotNull(JisKana.face(code, false))
        Key(plain.toString(), KeyAction.Kana(plain, checkNotNull(JisKana.face(code, true))))
    }

    private fun japaneseMark(key: Key): Key = when (key.action) {
        KeyAction.Punctuation(',') -> Key("、", "", key.action, key.weight, key.function, "")
        KeyAction.Punctuation('.') -> Key("。", "", key.action, key.weight, key.function, "")
        else -> key
    }

    fun symbolsKey(weight: Float) = Key.fn("符", KeyAction.Symbols, weight)

    fun nineKey(): List<List<Key>> = listOf(
        row(
            Key("1", "，。?!", KeyAction.Digit('1'), 1f, false),
            Key("2", "abc", KeyAction.Digit('2'), 1f, false),
            Key("3", "def", KeyAction.Digit('3'), 1f, false),
            Key.icon("delete", KeyAction.Delete, NINE_SIDE_WEIGHT, true)
        ),
        row(
            Key("4", "ghi", KeyAction.Digit('4'), 1f, false),
            Key("5", "jkl", KeyAction.Digit('5'), 1f, false),
            Key("6", "mno", KeyAction.Digit('6'), 1f, false),
            Key.fn("重输", KeyAction.Retype, NINE_SIDE_WEIGHT)
        ),
        row(
            Key("7", "pqrs", KeyAction.Digit('7'), 1f, false),
            Key("8", "tuv", KeyAction.Digit('8'), 1f, false),
            Key("9", "wxyz", KeyAction.Digit('9'), 1f, false),
            Key.fn("0", KeyAction.Digit('0'), NINE_SIDE_WEIGHT)
        ),
        row(
            symbolsKey(1f),
            Key.fn("123", KeyAction.NumberGrid, 1f),
            Key("空格", "", KeyAction.Space, 2.55f, false, ""),
            Key.icon("globe", KeyAction.Language, 1f, true),
            Key.icon("enter", KeyAction.Enter, 1.2f, false)
        )
    )

    fun fourteenKey(): List<List<Key>> = grouped(
        listOf("qw", "er", "ty", "ui", "op"),
        listOf("as", "df", "gh", "jk", "l"),
        listOf("zx", "cv", "bn", "m")
    )

    fun eighteenKey(): List<List<Key>> = grouped(
        listOf("q", "we", "rt", "y", "u", "io", "p"),
        listOf("a", "sd", "fg", "h", "jk", "l"),
        listOf("z", "xc", "v", "bn", "m")
    )

    private fun grouped(top: List<String>, middle: List<String>, low: List<String>): List<List<Key>> = listOf(
        top.map(::group),
        middle.map(::group),
        listOf(Key.fn("分词", KeyAction.Separator, 55f / 35f)) + low.map(::group) +
            Key.icon("delete", KeyAction.Delete, 55f / 35f, true),
        bottomRow()
    )

    private fun bottomRow(): List<Key> = row(
        symbolsKey(TOGGLE_WEIGHT),
        Key.fn("123", KeyAction.NumberGrid, TOGGLE_WEIGHT),
        Key("，", "", KeyAction.Punctuation(','), MARK_WEIGHT, true, ""),
        Key("拼音", "", KeyAction.Space, SPACE_WEIGHT, false, ""),
        Key("。", "", KeyAction.Punctuation('.'), MARK_WEIGHT, true, ""),
        Key.icon("globe", KeyAction.Language, LANG_WEIGHT, true),
        Key.icon("enter", KeyAction.Enter, ENTER_WEIGHT, false)
    )

    fun combined(rows: List<List<Key>>): List<List<Key>> {
        val last = rows.lastOrNull() ?: return rows
        val symbols = last.firstOrNull { it.action == KeyAction.Symbols } ?: return rows
        val digits = last.firstOrNull { it.action == KeyAction.NumberGrid } ?: return rows
        val space = last.firstOrNull { it.action == KeyAction.Space }
        val comma = last.firstOrNull { it.action == KeyAction.Punctuation(',') }
        val period = last.firstOrNull { it.action == KeyAction.Punctuation('.') }
        val globe = last.firstOrNull { it.action == KeyAction.Language }
        val enter = last.firstOrNull { it.action == KeyAction.Enter }
        if (comma != null && period != null && globe != null && enter != null && space != null) {
            val edge = 55f / 35f
            val total = last.sumOf { it.weight.toDouble() }.toFloat()
            val spaceWeight = total - edge * 2 - 3f
            val joined = listOf(
                Key("?123", "", KeyAction.NumberPage, edge, true, "circle"),
                Key(comma.label, comma.subLabel, comma.action, 1f, comma.function, comma.icon),
                Key.icon("globe", KeyAction.Language, 1f, globe.function),
                Key(space.label, space.subLabel, space.action, spaceWeight, space.function, space.icon),
                Key(period.label, period.subLabel, period.action, 1f, period.function, period.icon),
                Key.icon("enter", KeyAction.Enter, edge, enter.function)
            )
            return rows.dropLast(1) + listOf(joined)
        }
        val freed = symbols.weight + digits.weight - COMBINED_WEIGHT
        val joined = last.mapNotNull { key ->
            when (key.action) {
                KeyAction.Symbols -> Key("?123", "", KeyAction.NumberPage, COMBINED_WEIGHT, true, "circle")
                KeyAction.NumberGrid -> null
                KeyAction.Space -> Key(key.label, key.subLabel, key.action, key.weight + freed, key.function, key.icon)
                else -> key
            }
        }
        return rows.dropLast(1) + listOf(joined)
    }

    private fun group(letters: String): Key = Key(letters, KeyAction.Group(letters))

    private const val NINE_SIDE_WEIGHT = 0.8f
    private const val TOGGLE_WEIGHT = 1.2f
    private const val MARK_WEIGHT = 0.9f
    private const val LANG_WEIGHT = 1.28f
    private const val SPACE_WEIGHT = 3.65f
    private const val ENTER_WEIGHT = 1.5f
    private const val COMBINED_WEIGHT = 55f / 35f

    private val ZHUYIN_ROWS = arrayOf(
        "1" to "ㄅ", "2" to "ㄉ", "3" to "ˇ", "4" to "ˋ", "5" to "ㄓ", "6" to "ˊ",
        "7" to "˙", "8" to "ㄚ", "9" to "ㄞ", "0" to "ㄢ", "-" to "ㄦ"
    )
    private val ZHUYIN_ROW2 = arrayOf(
        "q" to "ㄆ", "w" to "ㄊ", "e" to "ㄍ", "r" to "ㄐ", "t" to "ㄔ", "y" to "ㄗ",
        "u" to "ㄧ", "i" to "ㄛ", "o" to "ㄟ", "p" to "ㄣ"
    )
    private val ZHUYIN_ROW3 = arrayOf(
        "a" to "ㄇ", "s" to "ㄋ", "d" to "ㄎ", "f" to "ㄑ", "g" to "ㄕ", "h" to "ㄘ",
        "j" to "ㄨ", "k" to "ㄜ", "l" to "ㄠ", ";" to "ㄤ"
    )
    private val ZHUYIN_ROW4 = arrayOf(
        "z" to "ㄈ", "x" to "ㄌ", "c" to "ㄏ", "v" to "ㄒ", "b" to "ㄖ", "n" to "ㄙ",
        "m" to "ㄩ", "," to "ㄝ", "." to "ㄡ", "/" to "ㄥ"
    )

    private val ZHUYIN_COMMA_ALTERNATES = listOf("？", "！", "：")
    private val ZHUYIN_PERIOD_ALTERNATES = listOf("「", "」", "『", "』")

    fun zhuyin(): List<List<Key>> {
        val rows = ArrayList<List<Key>>()
        rows.add(row(*zhuyinKeys(ZHUYIN_ROWS)))
        rows.add(row(*zhuyinKeys(ZHUYIN_ROW2)))
        rows.add(row(*zhuyinKeys(ZHUYIN_ROW3)))
        rows.add(row(*zhuyinKeys(ZHUYIN_ROW4)))
        rows.add(
            row(
                Key.fn("中/英", KeyAction.Language, 1.2f),
                Key.fn("符", KeyAction.Symbols, 1.1f),
                Key("，", "", KeyAction.Punctuation(','), 1f, true, "", ZHUYIN_COMMA_ALTERNATES),
                Key("空格", KeyAction.Space, 2.6f, true),
                Key("。", "", KeyAction.Punctuation('.'), 1f, true, "", ZHUYIN_PERIOD_ALTERNATES),
                Key.icon("enter", KeyAction.Enter, 1.3f, false),
                Key.icon("delete", KeyAction.Delete, 1.4f, true)
            )
        )
        return rows
    }

    private fun zhuyinKeys(pairs: Array<Pair<String, String>>): Array<Key> = Array(pairs.size) { i ->
        val (code, symbol) = pairs[i]
        Key(symbol, code, KeyAction.Zhuyin(code.single()), 1f, false)
    }

    private fun letter(ch: String): Key = Key(ch, KeyAction.Letter(ch.single()))

    private fun row(vararg keys: Key): List<Key> {
        val list = ArrayList<Key>()
        for (key in keys) list.add(key)
        return list
    }

    private val POPUP_PRESET: Map<String, Array<String>> = hashMapOf(
        "q" to arrayOf("Q", "1"),
        "w" to arrayOf("W", "2"),
        "e" to arrayOf("E", "ê", "ë", "ē", "é", "ě", "è", "ė", "ę", "ə"),
        "r" to arrayOf("R", "4"),
        "t" to arrayOf("T", "5"),
        "y" to arrayOf("Y", "ÿ", "ұ", "ү", "ӯ", "ў"),
        "u" to arrayOf("U", "û", "ü", "ū", "ú", "ǔ", "ù"),
        "i" to arrayOf("I", "î", "ï", "ī", "í", "ǐ", "ì", "į", "ı"),
        "o" to arrayOf("O", "ô", "ö", "ō", "ó", "ǒ", "ò", "œ", "ø", "õ"),
        "p" to arrayOf("P", "0"),
        "a" to arrayOf("A", "â", "ä", "ā", "á", "ǎ", "à", "æ", "ã", "å", "ą"),
        "s" to arrayOf("S", "ß", "ś", "š", "ş"),
        "d" to arrayOf("D", "ð"),
        "f" to arrayOf("F"),
        "g" to arrayOf("G", "ğ"),
        "h" to arrayOf("H"),
        "j" to arrayOf("J"),
        "k" to arrayOf("K", "[", "{"),
        "l" to arrayOf("L", "]", "}", "ł"),
        "z" to arrayOf("Z", "'", "`", "ž", "ź", "ż"),
        "x" to arrayOf("X", "×"),
        "c" to arrayOf("C", "ç", "ć", "č"),
        "v" to arrayOf("V", "¿", "ǖ", "ǘ", "ǚ", "ǜ"),
        "b" to arrayOf("B", "¡"),
        "n" to arrayOf("N", "ñ", "ń"),
        "m" to arrayOf("M", "\\"),
        "0" to arrayOf("∅", "ⁿ", "⁰"),
        "1" to arrayOf("¹", "½", "⅓", "¼", "⅕", "⅙", "⅐", "⅛", "⅑", "⅒"),
        "2" to arrayOf("²", "⅖", "⅔"),
        "3" to arrayOf("³", "⅗", "¾", "⅜"),
        "4" to arrayOf("⁴", "⅘"),
        "5" to arrayOf("⁵", "⅝", "⅚"),
        "6" to arrayOf("⁶"),
        "7" to arrayOf("⁷", "⅞"),
        "8" to arrayOf("⁸"),
        "9" to arrayOf("⁹"),
        "." to arrayOf(",", "?", "!", ":", ";", "_", "%", "$", "^", "&"),
        "-" to arrayOf("—", "–", "·"),
        "?" to arrayOf("¿", "‽"),
        "'" to arrayOf("‘", "’", "‚", "›", "‹"),
        "!" to arrayOf("¡"),
        "\"" to arrayOf("“", "”", "„", "»", "«"),
        "/" to arrayOf("÷"),
        "#" to arrayOf("№"),
        "%" to arrayOf("‰", "℅"),
        "^" to arrayOf("↑", "↓", "←", "→"),
        "+" to arrayOf("±"),
        "<" to arrayOf("≤", "«", "‹", "⟨"),
        "=" to arrayOf("∞", "≠", "≈"),
        ">" to arrayOf("≥", "»", "›", "⟩"),
        "$" to arrayOf("¢", "€", "£", "¥", "₹", "₽", "₺", "₩", "₱", "₿")
    )

    fun popupPreset(label: String?): Array<String>? {
        if (label == null) return null
        return POPUP_PRESET[label] ?: POPUP_PRESET[label.uppercase(Locale.getDefault())]
    }
}
