/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.home

import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import app.msime.android.R
import app.msime.android.services.describeRejection
import app.msime.android.services.voice.ModelList
import app.msime.android.services.voice.PendingCheck
import app.msime.android.services.voice.VoiceChecks
import app.msime.android.services.voice.VoiceStatus
import app.msime.android.services.voice.text
import app.msime.android.theme.Ui
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class VoiceCheckActivity : SubPageActivity() {
    private val checks by lazy { VoiceChecks.open(this) }
    private var test: PendingCheck? = null
    private var query: PendingCheck? = null

    override fun content(): View {
        val rows = LinearLayout(this)
        rows.orientation = LinearLayout.VERTICAL
        val padding = Ui.dp(this, 16f)
        rows.setPadding(padding, padding, padding, padding)
        action(rows, R.string.voice_test, R.string.voice_test_summary, ::testConfiguration)
        action(rows, R.string.voice_models, R.string.voice_models_summary, ::queryModels)
        return ScrollView(this).apply { addView(rows) }
    }

    override fun onDestroy() {
        test?.cancel()
        query?.cancel()
        checks.close()
        super.onDestroy()
    }

    private fun action(rows: LinearLayout, title: Int, summary: Int, run: (TextView) -> Unit) {
        val result = TextView(this)
        rows.addView(Ui.row(this, 0, getString(title), getString(summary), null) { run(result) })
        rows.addView(result)
    }

    private fun testConfiguration(result: TextView) {
        test?.cancel()
        result.setText(R.string.voice_testing)
        test = checks.testConfiguration { status ->
            result.text = status?.let(::describe) ?: getString(R.string.voice_test_passed)
        }
    }

    private fun queryModels(result: TextView) {
        query?.cancel()
        result.setText(R.string.voice_querying)
        query = checks.listPolishModels { models -> show(result, models) }
    }

    private fun show(result: TextView, models: ModelList) {
        when (models) {
            is ModelList.Failed -> result.text = describe(models.status)

            is ModelList.Names -> {
                result.text = getString(R.string.voice_models_found, models.names.size)
                if (models.names.isNotEmpty()) choose(result, models.names)
            }
        }
    }

    private fun describe(status: VoiceStatus): String =
        status.text(::getString) { describeRejection(::getString, it.reason, it.status, it.code) }

    private fun choose(result: TextView, names: List<String>) {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.voice_models)
            .setItems(names.toTypedArray()) { _, index ->
                checks.choosePolishModel(names[index])
                result.text = getString(R.string.voice_model_chosen, names[index])
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }
}
