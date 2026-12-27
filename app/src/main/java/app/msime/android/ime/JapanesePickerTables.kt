/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.content.Context
import app.msime.android.R
import app.msime.android.core.MsimeEngine

private val JAPANESE_SYMBOLS = listOf(
    "、", "。", "！", "？", "「", "」", "『", "』", "（", "）", "；", "：", "・", "〜", "…", "‥", "【", "】", "〔", "〕", "※"
)

class JapanesePickerTables(
    private val tables: PickerTables,
    private val mode: () -> Int,
    private val title: () -> String
) : PickerTables by tables {
    private val japanese: Boolean
        get() = mode() == MsimeEngine.MODE_JAPANESE

    override fun symbolGroups(): List<String> =
        if (japanese) listOf(title()) + tables.symbolGroups() else tables.symbolGroups()

    override fun symbols(group: Int): List<String> = when {
        !japanese -> tables.symbols(group)
        group == 0 -> JAPANESE_SYMBOLS
        else -> tables.symbols(group - 1)
    }
}

fun japaneseTables(context: Context, languages: LanguageState, engine: () -> MsimeEngine): PickerTables =
    JapanesePickerTables(EnginePickerTables(engine), { languages.mode }) {
        context.getString(R.string.japanese_symbol_page)
    }
