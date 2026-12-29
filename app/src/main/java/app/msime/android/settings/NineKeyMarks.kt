/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.settings

class NineKeyMarks(private val store: SettingsStore) {
    enum class Refusal { EMPTY, TOO_LONG, REPEATED, FULL }

    fun read(): List<String> {
        val stored = store.read(SettingKeys.AndroidNineKeyMarks).orEmpty()
        return stored.split(SEPARATOR).filter(::fits).distinct().take(MAX_COUNT).ifEmpty { DEFAULT }
    }

    fun write(marks: List<String>) = store.setString(
        SettingKeys.AndroidNineKeyMarks.STORAGE,
        if (marks == DEFAULT) "" else marks.joinToString(SEPARATOR)
    )

    fun restore() = write(DEFAULT)

    fun refusal(mark: String): Refusal? {
        val marks = read()
        return when {
            mark.isEmpty() -> Refusal.EMPTY
            !fits(mark) -> Refusal.TOO_LONG
            mark in marks -> Refusal.REPEATED
            marks.size >= MAX_COUNT -> Refusal.FULL
            else -> null
        }
    }

    private fun fits(mark: String): Boolean =
        mark.isNotEmpty() && SEPARATOR !in mark && mark.codePointCount(0, mark.length) <= MAX_LENGTH

    companion object {
        val DEFAULT = listOf("，", "。", "？", "！", "：", "、")
        const val MAX_COUNT = 20
        const val MAX_LENGTH = 4
        private const val SEPARATOR = "\n"
    }
}
