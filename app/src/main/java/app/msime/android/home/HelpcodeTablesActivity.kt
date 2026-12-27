/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.home

import app.msime.android.R
import app.msime.android.data.custom.Import
import app.msime.android.data.custom.TableEntry
import app.msime.android.data.custom.helpcodeTables
import app.msime.android.settings.CustomSchemeChoice
import app.msime.android.settings.HelpcodeUse
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import java.io.InputStream

class HelpcodeTablesActivity : ImportedFilesActivity() {
    private val library by lazy { helpcodeTables(filesDir) }
    private val choice by lazy { CustomSchemeChoice(SettingsStore(this)) }

    override fun importFile(fileName: String, input: InputStream, replace: Boolean): Import =
        library.import(fileName, input, replace)

    override fun refresh() {
        rows.removeAllViews()
        val tables = library.list()
        val labels = resources.getStringArray(R.array.custom_builtin_tables)
        val all = SettingKeys.HelpcodeQuanpinHelpcodeSchema.VALUES.zip(labels) +
            tables.map { CustomSchemeChoice.PREFIX + it.name to it.displayName }
        for (use in HelpcodeUse.values()) {
            val title = when (use) {
                HelpcodeUse.QUANPIN -> R.string.custom_table_quanpin
                HelpcodeUse.SHUANGPIN -> R.string.custom_table_shuangpin
            }
            val current = choice.table(use)
            val shown = all.firstOrNull { it.first == current }?.second ?: getString(R.string.custom_table_missing)
            row(getString(title), shown) {
                choose(
                    getString(title),
                    all.map { (value, label) ->
                        label to {
                            choice.useTable(use, value)
                            refresh()
                        }
                    }
                )
            }
        }
        heading(getString(R.string.custom_mine))
        for (table in tables) row(table.displayName, null) { open(table) }
        row(getString(R.string.custom_import), getString(R.string.custom_table_format)) { pickFile() }
    }

    private fun open(table: TableEntry) {
        choose(
            table.displayName,
            listOf(
                getString(R.string.custom_export) to { export("${table.name}.txt", library.export(table.name)) },
                getString(R.string.custom_delete) to { delete(table) }
            )
        )
    }

    private fun delete(table: TableEntry) {
        val used = HelpcodeUse.values().any { choice.table(it) == CustomSchemeChoice.PREFIX + table.name }
        val message = if (used) R.string.custom_table_delete_used else R.string.custom_delete_confirm
        confirm(getString(message, table.displayName)) {
            if (library.delete(table.name)) choice.forgetTable(table.name)
            refresh()
        }
    }
}
