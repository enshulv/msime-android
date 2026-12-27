/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.data.custom

import app.msime.android.engine.builtinShuangpinLayoutText
import app.msime.android.engine.checkShuangpinLayoutText
import app.msime.android.engine.encodeShuangpinReadings
import java.io.File

private val engineCheck = LayoutCheck { id, text ->
    val lines = checkShuangpinLayoutText(id, text).split('\n')
    LayoutReport(lines.first(), lines.drop(1))
}

fun shuangpinLayouts(filesDir: File): LayoutLibrary =
    LayoutLibrary(CustomFiles(File(filesDir, "shuangpin/custom"), "toml"), engineCheck)

fun helpcodeTables(filesDir: File): HelpcodeLibrary =
    HelpcodeLibrary(CustomFiles(File(filesDir, "helpcode/custom"), "txt"))

fun builtinShuangpinLayout(scheme: Int): String = builtinShuangpinLayoutText(scheme)

fun shuangpinReadings(layout: String, contexts: List<String>): List<String> =
    encodeShuangpinReadings("custom/old", layout, contexts.joinToString("\n")).split('\n')
