/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.data.custom

import java.io.IOException
import java.io.InputStream

sealed interface ImportDetail {
    data class TableStored(val characters: Int, val skippedLines: Int) : ImportDetail

    data class TranslationsStored(val summary: TranslationSummary) : ImportDetail
}

sealed interface ImportProblem {
    object WriteFailed : ImportProblem

    object LayoutTooLarge : ImportProblem

    object LayoutUnreadable : ImportProblem

    data class NoTableLine(val badLines: List<Int>) : ImportProblem

    data class NoTranslationLine(val badLines: List<Int>) : ImportProblem

    data class Layout(val code: LayoutErrorCode, val args: List<String>) : ImportProblem
}

sealed class Import {
    data class Saved(val name: String, val detail: ImportDetail? = null) : Import()

    data class Exists(val name: String) : Import()

    data class Rejected(val errors: List<ImportProblem>) : Import()

    object BadName : Import()

    object TooLarge : Import()

    object Unreadable : Import()
}

internal fun readImport(input: InputStream, limit: Int, accept: (ByteArray) -> Import): Import {
    val bytes = try {
        readAtMost(input, limit) ?: return Import.TooLarge
    } catch (e: IOException) {
        return Import.Unreadable
    }
    return accept(bytes)
}
