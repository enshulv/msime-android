/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.home

import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.format.Formatter
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import app.msime.android.R
import app.msime.android.resources.InstallResult
import app.msime.android.resources.OptionalResources
import app.msime.android.resources.ResourceSpec
import app.msime.android.resources.ResourceState
import app.msime.android.resources.optionalResources
import app.msime.android.settings.pageToast
import app.msime.android.theme.ThemeManager
import app.msime.android.theme.Ui
import app.msime.android.theme.pageContent
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.io.IOException
import java.util.concurrent.Executors

private const val REFRESH_MILLIS = 500L
private const val IMPORTING = "importing"

private val importExecutor = Executors.newSingleThreadExecutor()

class OptionalResourcesActivity : AppCompatActivity() {
    private lateinit var store: OptionalResources
    private val refreshers = mutableListOf<() -> Unit>()
    private val handler = Handler(Looper.getMainLooper())
    private var importing: String? = null

    private val picker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { source ->
        val id = importing
        if (source != null && id != null) importFrom(id, source)
    }

    private val tick = object : Runnable {
        override fun run() {
            refreshers.forEach { it() }
            handler.postDelayed(this, REFRESH_MILLIS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.applyToActivity(this)
        super.onCreate(savedInstanceState)
        importing = savedInstanceState?.getString(IMPORTING)
        store = optionalResources(this)
        val content = pageContent(getString(R.string.resources_title))
        for (spec in store.catalog.filter { it.offered }) content.addView(card(spec))
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(IMPORTING, importing)
    }

    override fun onResume() {
        super.onResume()
        store.catalog.filter { it.offered }.forEach { store.check(it.id) }
        tick.run()
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(tick)
    }

    private fun card(spec: ResourceSpec) = Ui.card(this).also { card ->
        val rows = inner(card)
        rows.addView(Ui.sectionHeader(this, getString(spec.name)))
        note(rows, getString(spec.purpose))
        note(
            rows,
            getString(
                R.string.resources_facts,
                size(spec.bytes),
                getString(spec.licence),
                getString(spec.attribution),
                source(spec)
            )
        )
        val status = note(rows, "") as TextView
        val download = button(R.string.resources_download) { confirm(spec) }
        val cancel = button(R.string.resources_cancel) { store.cancel(spec.id) }
        val import = button(R.string.resources_import) {
            importing = spec.id
            picker.launch(arrayOf("*/*"))
        }
        val delete = button(R.string.resources_delete) { confirmDelete(spec) }
        val licence = button(R.string.resources_licence) { showLicence(spec) }
        listOf(download, cancel, import, delete, licence).forEach { button ->
            val params = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            params.setMargins(0, Ui.dp(this, 4f), 0, Ui.dp(this, 4f))
            rows.addView(button, params)
        }
        refreshers.add {
            val state = store.state(spec.id)
            status.text = describe(state)
            val busy = state is ResourceState.Downloading || state is ResourceState.Unpacking
            val unavailable = state is ResourceState.Unavailable
            download.setText(if (unavailable) R.string.resources_download_again else R.string.resources_download)
            download.visibility = visibleIf(spec.url != null && !busy)
            cancel.visibility = visibleIf(busy)
            import.visibility = visibleIf(!busy)
            delete.visibility = visibleIf(state is ResourceState.Installed || unavailable)
        }
    }

    private fun button(label: Int, action: () -> Unit): MaterialButton =
        Ui.button(this, getString(label), true).also { it.setOnClickListener { action() } }

    private fun visibleIf(shown: Boolean) = if (shown) android.view.View.VISIBLE else android.view.View.GONE

    private fun size(bytes: Long) = Formatter.formatFileSize(this, bytes)

    private fun source(spec: ResourceSpec) = spec.url ?: getString(R.string.resources_import_only)

    private fun describe(state: ResourceState): String = when (state) {
        ResourceState.Absent -> getString(R.string.resources_absent)

        is ResourceState.Downloading ->
            getString(R.string.resources_downloading, size(state.received), size(state.total))

        is ResourceState.Unpacking ->
            getString(R.string.resources_unpacking, (state.done * 100 / maxOf(state.total, 1)).toInt())

        is ResourceState.Installed -> getString(R.string.resources_installed, state.version, size(state.bytes))

        ResourceState.Unavailable -> getString(R.string.resources_unavailable)
    }

    private fun confirm(spec: ResourceSpec) {
        ask(
            getString(R.string.resources_download),
            getString(
                R.string.resources_facts,
                size(spec.bytes),
                getString(spec.licence),
                getString(spec.attribution),
                source(spec)
            )
        ) { download(spec, meteredAllowed = false) }
    }

    private fun download(spec: ResourceSpec, meteredAllowed: Boolean) {
        store.download(spec.id, meteredAllowed) { result ->
            if (result != InstallResult.NEEDS_METERED_CONSENT) {
                report(result)
            } else if (!isFinishing && !isDestroyed) {
                ask(getString(R.string.resources_download), getString(R.string.resources_metered, size(spec.bytes))) {
                    download(spec, meteredAllowed = true)
                }
            }
        }
    }

    private fun confirmDelete(spec: ResourceSpec) {
        ask(getString(R.string.resources_delete), getString(spec.name)) { store.delete(spec.id) }
    }

    private fun showLicence(spec: ResourceSpec) {
        MaterialAlertDialogBuilder(this)
            .setTitle(spec.licence)
            .setMessage(store.licenceText(spec.id) ?: "${getString(spec.attribution)}\n${getString(spec.licence)}")
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    private fun ask(title: String, message: String, accepted: () -> Unit) {
        MaterialAlertDialogBuilder(this)
            .setTitle(title)
            .setMessage(message)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ -> accepted() }
            .show()
    }

    private fun importFrom(id: String, source: Uri) {
        val resolver = applicationContext.contentResolver
        importExecutor.execute {
            val result = try {
                resolver.openInputStream(source)?.use { store.import(id, it) } ?: InstallResult.STORAGE
            } catch (e: IOException) {
                InstallResult.STORAGE
            } catch (e: SecurityException) {
                InstallResult.STORAGE
            }
            runOnUiThread { report(result) }
        }
    }

    private fun report(result: InstallResult) {
        applicationContext.pageToast(resultMessage(result))
    }
}

internal fun resultMessage(result: InstallResult): Int = when (result) {
    InstallResult.INSTALLED -> R.string.resources_result_installed
    InstallResult.NO_SOURCE -> R.string.resources_import_only
    InstallResult.NEEDS_METERED_CONSENT, InstallResult.CANCELLED -> R.string.resources_result_cancelled
    InstallResult.NETWORK -> R.string.resources_result_network
    InstallResult.DIGEST_MISMATCH -> R.string.resources_result_digest
    InstallResult.NO_SPACE -> R.string.resources_result_space
    InstallResult.INVALID -> R.string.resources_result_invalid
    InstallResult.TOO_LARGE -> R.string.resources_result_too_large
    InstallResult.DOWNLOAD_TOO_LARGE -> R.string.resources_result_download_too_large
    InstallResult.BUSY -> R.string.resources_result_busy
    InstallResult.STORAGE -> R.string.resources_result_storage
}
