/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.home

import android.content.Intent
import android.widget.Toast
import app.msime.android.R
import app.msime.android.data.custom.CustomName
import app.msime.android.data.custom.Import
import app.msime.android.data.custom.LayoutEntry
import app.msime.android.data.custom.shuangpinLayouts
import app.msime.android.settings.CustomSchemeChoice
import app.msime.android.settings.LocalizedCatalog
import app.msime.android.settings.SettingControl
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.pageToast
import java.io.InputStream

class ShuangpinLayoutsActivity : ImportedFilesActivity() {
    private val library by lazy { shuangpinLayouts(filesDir) }
    private val choice by lazy { CustomSchemeChoice(SettingsStore(this)) }

    override fun importFile(fileName: String, input: InputStream, replace: Boolean): Import =
        library.import(fileName, input, replace)

    override fun refresh() {
        rows.removeAllViews()
        val builtins = builtinNames()
        val custom = choice.customLayout()
        val entries = library.list()
        entries.firstOrNull { it.name == custom }?.let { if (it.errors.isNotEmpty()) heading(failed(it)) }
        if (custom != null && entries.none { it.name == custom }) heading(getString(R.string.custom_layout_missing))
        heading(getString(R.string.custom_builtin))
        val builtin = SettingsStore(this).shuangpinScheme()
        builtins.forEachIndexed { index, name ->
            row(name, inUse(custom == null && builtin == index)) {
                choice.useBuiltinLayout(index)
                refresh()
            }
        }
        heading(getString(R.string.custom_mine))
        for (entry in entries) {
            val state = if (entry.errors.isNotEmpty()) {
                getString(R.string.custom_layout_broken)
            } else {
                inUse(custom == entry.name)
            }
            row(entry.displayName, state) { open(entry) }
        }
        row(getString(R.string.custom_layout_new), null) { pickTemplate(builtins) }
        row(getString(R.string.custom_import), null) { pickFile() }
    }

    private fun builtinNames(): List<String> {
        val entry = LocalizedCatalog.entries(this).first { it.key == SettingKeys.InputShuangpinSchema.KEY }
        return (entry.control as SettingControl.Choice).labels
    }

    private fun inUse(used: Boolean): String? = if (used) getString(R.string.custom_in_use) else null

    private fun failed(entry: LayoutEntry) =
        getString(R.string.custom_layout_failed, entry.displayName, resources.describe(entry.errors.first()))

    private fun open(entry: LayoutEntry) {
        val use = if (entry.errors.isEmpty()) {
            getString(R.string.custom_use) to {
                choice.useLayout(entry.name)
                refresh()
            }
        } else {
            getString(R.string.custom_layout_errors) to {
                tell(entry.displayName, resources.describe(entry.errors))
            }
        }
        choose(
            entry.displayName,
            listOf(
                use,
                getString(R.string.custom_edit) to { edit(entry.name, null) },
                getString(R.string.custom_export) to { export("${entry.name}.toml", library.export(entry.name)) },
                getString(R.string.custom_delete) to { delete(entry) }
            )
        )
    }

    private fun delete(entry: LayoutEntry) {
        val message = if (choice.customLayout() == entry.name) {
            R.string.custom_layout_delete_used
        } else {
            R.string.custom_delete_confirm
        }
        confirm(getString(message, entry.displayName)) {
            if (library.delete(entry.name)) choice.forgetLayout(entry.name)
            refresh()
        }
    }

    private fun pickTemplate(builtins: List<String>) {
        choose(
            getString(R.string.custom_layout_from),
            builtins.mapIndexed { index, name -> name to { nameNewLayout(index, "") } }
        )
    }

    private fun nameNewLayout(template: Int, typed: String) {
        askText(getString(R.string.custom_layout_name), typed) { name ->
            when {
                !CustomName.valid(name) -> retry(template, name, R.string.custom_bad_name)
                library.exists(name) -> retry(template, name, R.string.custom_exists)
                else -> edit(name, template)
            }
        }
    }

    private fun retry(template: Int, name: String, problem: Int) {
        pageToast(problem, Toast.LENGTH_LONG)
        nameNewLayout(template, name)
    }

    private fun edit(name: String, template: Int?) {
        val intent = Intent(this, ShuangpinLayoutEditorActivity::class.java)
            .putExtra(ShuangpinLayoutEditorActivity.EXTRA_NAME, name)
        if (template != null) intent.putExtra(ShuangpinLayoutEditorActivity.EXTRA_TEMPLATE, template)
        startActivity(intent)
    }
}
