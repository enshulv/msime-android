/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import app.msime.android.panels.ToolbarTool

class KeyAlternatives(
    val labels: Array<String>,
    val ranked: Boolean = false,
    val icons: List<Int> = emptyList(),
    val action: (String) -> KeyAction
) {
    fun shownAs(face: (String) -> String): KeyAlternatives {
        val faces = labels.map(face)
        return KeyAlternatives(faces.toTypedArray(), ranked) { chosen -> action(labels[faces.indexOf(chosen)]) }
    }

    companion object {
        private const val NINE_KEY_DIGITS = "23456789"
        private val NINE_KEY_LETTERS = arrayOf("ABC", "DEF", "GHI", "JKL", "MNO", "PQRS", "TUV", "WXYZ")

        private val CHINESE_COMPANIONS = mapOf("$" to "￥", "`" to "·")

        fun marks(marks: List<Char>, face: (Char) -> String): KeyAlternatives {
            val faces = marks.map(face)
            return KeyAlternatives(faces.toTypedArray()) { chosen ->
                KeyAction.Punctuation(marks[faces.indexOf(chosen)])
            }
        }

        fun tools(tools: Map<ToolbarTool, Int>, name: (ToolbarTool) -> String): KeyAlternatives {
            val offered = tools.keys.toList()
            val names = offered.map(name)
            return KeyAlternatives(names.toTypedArray(), icons = tools.values.toList()) { chosen ->
                KeyAction.Tool(offered[names.indexOf(chosen)])
            }
        }

        fun of(
            action: KeyAction,
            alternates: List<String> = emptyList(),
            printed: String = "",
            chinese: Boolean = false
        ): KeyAlternatives? = when {
            action is KeyAction.Letter ->
                letter(KeyboardLayouts.popupPreset(action.char.toString()), printed, chinese)

            alternates.isNotEmpty() -> literals(alternates.toTypedArray())

            action is KeyAction.Digit -> exactLetters(action.digit)

            else -> null
        }

        private fun letter(preset: Array<String>?, printed: String, chinese: Boolean): KeyAlternatives? {
            if (preset == null) return null
            val first = listOfNotNull(
                printed.takeIf { it.isNotEmpty() },
                preset.firstOrNull { it.length == 1 && it[0].isUpperCase() }
            )
            val offered = first + preset.filterNot { it in first }
            val companions = if (chinese) offered.mapNotNull(CHINESE_COMPANIONS::get) else emptyList()
            return literals((offered + companions).toTypedArray(), ranked = true)
        }

        private fun literals(preset: Array<String>?, ranked: Boolean = false): KeyAlternatives? {
            if (preset == null || preset.isEmpty()) return null
            return KeyAlternatives(preset, ranked) { KeyAction.Literal(it) }
        }

        private fun exactLetters(digit: Char): KeyAlternatives? {
            val index = NINE_KEY_DIGITS.indexOf(digit)
            if (index < 0) return null
            val letters = NINE_KEY_LETTERS[index].map(Char::toString)
            return KeyAlternatives((listOf(digit.toString()) + letters).toTypedArray()) { label ->
                if (label in letters) KeyAction.Letter(label.single()) else KeyAction.Literal(label)
            }
        }
    }
}
