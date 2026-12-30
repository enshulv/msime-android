/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.home

import android.os.Bundle
import app.msime.android.R
import app.msime.android.data.BundledDictionaries
import app.msime.android.data.TableImport
import app.msime.android.data.TableProblem
import app.msime.android.data.WubiTables
import app.msime.android.data.custom.Import
import app.msime.android.data.custom.ImportDetail
import app.msime.android.data.custom.ImportProblem
import app.msime.android.data.dataExecutor
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.read
import java.io.InputStream

private const val CHOSEN = "chosen_version"

class WubiTablesActivity : ImportedFilesActivity() {
    private val tables by lazy { WubiTables(filesDir) }
    private var chosen = 0
    private var importing = false

    override fun onCreate(savedInstanceState: Bundle?) {
        chosen = savedInstanceState?.getInt(CHOSEN) ?: 0
        super.onCreate(savedInstanceState)
        val partial = tables
        dataExecutor.execute { partial.discardPartial() }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(CHOSEN, chosen)
    }

    override fun importFile(fileName: String, input: InputStream, replace: Boolean): Import {
        val version = chosen
        runOnUiThread { showImporting(true) }
        return try {
            outcome(version, tables.import(version, input, cacheDir))
        } finally {
            runOnUiThread { showImporting(false) }
        }
    }

    override fun refresh() {
        rows.removeAllViews()
        if (importing) row(getString(R.string.wubi_table_importing), null) {}
        for (version in WubiTables.versions) {
            val state = when {
                tables.imported(version).isFile -> R.string.wubi_table_imported
                tables.available(version) -> R.string.wubi_table_shipped
                else -> R.string.wubi_table_none
            }
            row(getString(WUBI_TABLE_NAMES[version]), getString(state)) { open(version) }
        }
        explain(getString(R.string.wubi_table_format_title), getString(R.string.wubi_table_format))
    }

    private fun showImporting(now: Boolean) {
        importing = now
        if (!isDestroyed) refresh()
    }

    private fun open(version: Int) {
        if (importing) return
        chosen = version
        if (!tables.imported(version).isFile) return pickFile()
        choose(
            getString(WUBI_TABLE_NAMES[version]),
            listOf(
                getString(R.string.wubi_table_import) to { pickFile() },
                getString(R.string.wubi_table_delete) to { delete(version) }
            )
        )
    }

    private fun delete(version: Int) {
        val message = if (version in WubiTables.shipped) {
            R.string.wubi_table_delete_to_shipped
        } else {
            R.string.wubi_table_delete_to_none
        }
        confirm(getString(message, getString(WUBI_TABLE_NAMES[version]))) {
            tables.delete(version)
            refresh()
        }
    }

    private fun outcome(version: Int, done: TableImport): Import = when (done.problem) {
        TableProblem.NONE -> {
            val used = BundledDictionaries.wubiVersion(SettingsStore(this).read(SettingKeys.InputWubiSchema))
            Import.Saved(
                getString(WUBI_TABLE_NAMES[version]),
                ImportDetail.CodeTableStored(version, done.entries, done.skipped, done.badLines, used == version)
            )
        }

        TableProblem.UNREADABLE -> Import.Unreadable

        TableProblem.WRITE_FAILED -> Import.Rejected(listOf(ImportProblem.WriteFailed))

        else -> Import.Rejected(listOf(ImportProblem.CodeTable(done.problem)))
    }
}

internal val WUBI_TABLE_NAMES = listOf(
    R.string.wubi_table_86,
    R.string.wubi_table_98,
    R.string.wubi_table_new_century
)
