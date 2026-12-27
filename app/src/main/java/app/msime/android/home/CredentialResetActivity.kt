/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.home

import android.view.View
import android.widget.LinearLayout
import android.widget.Toast
import app.msime.android.R
import app.msime.android.services.clearSavedSecrets
import app.msime.android.settings.pageToast
import app.msime.android.theme.Ui
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class CredentialResetActivity : SubPageActivity() {
    override fun content(): View {
        val column = LinearLayout(this)
        column.orientation = LinearLayout.VERTICAL
        val side = Ui.dp(this, SIDE_PADDING)
        column.setPadding(side, side, side, side)
        val explanation = android.widget.TextView(this)
        explanation.text = getString(R.string.credential_reset_explanation)
        column.addView(explanation)
        val clear = Ui.button(this, getString(R.string.credential_reset_action), true)
        clear.setOnClickListener { ask() }
        column.addView(clear)
        return column
    }

    private fun ask() {
        MaterialAlertDialogBuilder(this)
            .setMessage(R.string.credential_reset_confirm)
            .setPositiveButton(R.string.confirm) { _, _ -> reset() }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun reset() {
        val message = if (clearSavedSecrets(this)) {
            R.string.credential_reset_done
        } else {
            R.string.credential_reset_failed
        }
        pageToast(message, Toast.LENGTH_LONG)
    }

    private companion object {
        const val SIDE_PADDING = 16f
    }
}
