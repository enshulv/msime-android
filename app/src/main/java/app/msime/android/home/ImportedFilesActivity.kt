/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.home

import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import app.msime.android.R
import app.msime.android.data.custom.Import
import app.msime.android.data.dataExecutor
import app.msime.android.settings.pageToast
import app.msime.android.theme.ThemeManager
import app.msime.android.theme.Ui
import app.msime.android.theme.pageContent
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.io.IOException
import java.io.InputStream

abstract class ImportedFilesActivity : AppCompatActivity() {
    protected lateinit var rows: LinearLayout
    private var exporting: ByteArray? = null

    private val opener = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) receive(uri, displayName(uri), false)
    }

    private val creator = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        val bytes = exporting
        exporting = null
        if (uri != null && bytes != null) write(uri, bytes)
    }

    protected abstract fun importFile(fileName: String, input: InputStream, replace: Boolean): Import

    protected abstract fun refresh()

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.applyToActivity(this)
        super.onCreate(savedInstanceState)
        rows = pageContent(title.toString())
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    protected fun heading(text: String) {
        rows.addView(Ui.sectionHeader(this, text))
    }

    protected fun explain(title: String, text: String) {
        heading(title)
        rows.addView(
            TextView(this).apply {
                this.text = text
                textSize = 12f
                typeface = Ui.regular(context)
                setTextColor(Ui.attrColor(context, com.google.android.material.R.attr.colorOnSurfaceVariant))
                setPadding(Ui.dp(context, 8f), 0, Ui.dp(context, 8f), 0)
            }
        )
    }

    protected fun row(title: String, subtitle: String?, onClick: () -> Unit) {
        rows.addView(Ui.row(this, 0, title, subtitle, null) { onClick() })
    }

    protected fun choose(title: String, actions: List<Pair<String, () -> Unit>>) {
        MaterialAlertDialogBuilder(this)
            .setTitle(title)
            .setItems(actions.map { it.first }.toTypedArray()) { _, which -> actions[which].second() }
            .show()
    }

    protected fun tell(title: String, message: String) {
        MaterialAlertDialogBuilder(this)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton(R.string.close, null)
            .show()
    }

    protected fun confirm(message: String, onAccept: () -> Unit) {
        MaterialAlertDialogBuilder(this)
            .setMessage(message)
            .setPositiveButton(R.string.confirm) { _, _ -> onAccept() }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    protected fun pickFile() = opener.launch(arrayOf("*/*"))

    protected fun export(fileName: String, bytes: ByteArray?) {
        if (bytes == null) return tell(fileName, getString(R.string.custom_unreadable))
        exporting = bytes
        creator.launch(fileName)
    }

    private fun write(uri: Uri, bytes: ByteArray) {
        dataExecutor.execute {
            val written = try {
                contentResolver.openOutputStream(uri, "wt")?.use { it.write(bytes) } != null
            } catch (e: IOException) {
                false
            }
            val message = if (written) R.string.custom_exported else R.string.custom_export_failed
            runOnUiThread { pageToast(message) }
        }
    }

    private fun displayName(uri: Uri): String =
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        } ?: uri.lastPathSegment.orEmpty()

    private fun receive(uri: Uri, fileName: String, replace: Boolean) {
        dataExecutor.execute {
            val outcome = try {
                contentResolver.openInputStream(uri)?.use { importFile(fileName, it, replace) }
            } catch (e: IOException) {
                null
            } catch (e: SecurityException) {
                null
            } ?: Import.Unreadable
            runOnUiThread { report(uri, fileName, outcome) }
        }
    }

    private fun report(uri: Uri, fileName: String, outcome: Import) {
        if (isFinishing || isDestroyed) return
        when (outcome) {
            is Import.Saved -> {
                tell(getString(R.string.custom_imported), outcome.detail?.let(resources::describe) ?: outcome.name)
                refresh()
            }

            is Import.Exists -> askAboutExisting(uri, fileName)

            is Import.Rejected -> tell(getString(R.string.custom_import_failed), resources.describe(outcome.errors))

            Import.BadName -> askForName(uri, fileName, R.string.custom_bad_name)

            Import.TooLarge -> tell(getString(R.string.custom_import_failed), getString(R.string.custom_too_large))

            Import.Unreadable -> tell(getString(R.string.custom_import_failed), getString(R.string.custom_unreadable))
        }
    }

    private fun askAboutExisting(uri: Uri, fileName: String) {
        val builder = MaterialAlertDialogBuilder(this)
            .setMessage(R.string.custom_exists)
            .setPositiveButton(R.string.custom_replace) { _, _ -> receive(uri, fileName, true) }
            .setNegativeButton(R.string.cancel, null)
        if (renames) {
            builder.setNeutralButton(R.string.custom_rename) { _, _ ->
                askForName(uri, fileName, R.string.custom_rename)
            }
        }
        builder.show()
    }

    protected open val renames: Boolean = true

    private fun askForName(uri: Uri, fileName: String, title: Int) {
        askText(getString(title), fileName) { receive(uri, it, false) }
    }

    protected fun askText(title: String, current: String, onDone: (String) -> Unit) {
        val field = android.widget.EditText(this).apply {
            isSingleLine = true
            setText(current)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(title)
            .setView(field)
            .setPositiveButton(R.string.confirm) { _, _ -> onDone(field.text.toString().trim()) }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }
}
