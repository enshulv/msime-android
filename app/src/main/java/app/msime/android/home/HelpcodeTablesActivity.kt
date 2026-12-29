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
        val builtin = SettingKeys.HelpcodeQuanpinHelpcodeSchema.VALUES - CustomSchemeChoice.WITHDRAWN_TABLES.toSet()
        val all = builtin.zip(labels) + tables.map { CustomSchemeChoice.PREFIX + it.name to it.displayName }
        for (use in HelpcodeUse.values()) {
            val title = when (use) {
                HelpcodeUse.QUANPIN -> R.string.custom_table_quanpin
                HelpcodeUse.SHUANGPIN -> R.string.custom_table_shuangpin
            }
            val current = choice.tableName(use)
            val shown = all.firstOrNull { it.first == current }?.second ?: unavailable(choice.table(use))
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

    private fun unavailable(stored: String): String {
        val withdrawn = CustomSchemeChoice.WITHDRAWN_TABLES.indexOf(stored)
        if (withdrawn < 0) return getString(R.string.custom_table_missing)
        val label = resources.getStringArray(R.array.custom_withdrawn_tables)[withdrawn]
        return getString(R.string.custom_table_withdrawn, label, "$stored.txt")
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
        val value = CustomSchemeChoice.PREFIX + table.name
        val used = HelpcodeUse.values().filter { choice.tableName(it) == value }
        val message = when {
            used.isEmpty() -> R.string.custom_delete_confirm
            used.all { choice.table(it) != value } -> R.string.custom_table_delete_used_none
            else -> R.string.custom_table_delete_used
        }
        confirm(getString(message, table.displayName)) {
            if (library.delete(table.name)) choice.forgetTable(table.name)
            refresh()
        }
    }
}
