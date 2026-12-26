/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.home

import app.msime.android.R
import app.msime.android.data.CustomTranslations
import app.msime.android.data.custom.Import
import app.msime.android.data.custom.TranslationFile
import java.io.File
import java.io.InputStream

class TranslationFileActivity : ImportedFilesActivity() {
    private val file by lazy { TranslationFile(File(filesDir, CustomTranslations.FILE_NAME)) }

    override val renames: Boolean = false

    override fun importFile(fileName: String, input: InputStream, replace: Boolean): Import =
        file.import(input, replace)

    override fun refresh() {
        rows.removeAllViews()
        heading(getString(R.string.custom_translation_format))
        row(getString(R.string.custom_import), null) { pickFile() }
        val summary = file.summary() ?: return
        row(
            getString(R.string.custom_translation_current),
            getString(R.string.custom_translation_counts, summary.entries, summary.badLines.size)
        ) {
            choose(
                getString(R.string.custom_translation_current),
                listOf(
                    getString(R.string.custom_export) to { export(CustomTranslations.FILE_NAME, file.export()) },
                    getString(R.string.custom_delete) to {
                        confirm(getString(R.string.custom_delete_confirm, CustomTranslations.FILE_NAME)) {
                            file.delete()
                            refresh()
                        }
                    }
                )
            )
        }
    }
}
