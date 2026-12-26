/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 * Setup checklist layout adapted from fcitx5-android ui/setup/SetupFragment.kt.
 */
package app.msime.android.home

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.inputmethod.InputMethodInfo
import android.view.inputmethod.InputMethodManager
import android.widget.LinearLayout
import androidx.appcompat.app.AppCompatActivity
import app.msime.android.R
import app.msime.android.dictionary.DictionaryActivity
import app.msime.android.settings.SettingsActivity
import app.msime.android.settings.ui.TraditionalDisplay
import app.msime.android.theme.ThemeManager
import app.msime.android.theme.Ui
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class HomeActivity : AppCompatActivity() {
    private lateinit var rows: LinearLayout
    private var style = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.applyToActivity(this)
        super.onCreate(savedInstanceState)
        style = currentStyle()
        setContentView(R.layout.activity_home)

        val toolbar: MaterialToolbar = findViewById(R.id.toolbar)
        toolbar.setTitle(R.string.app_name)
        rows = findViewById(R.id.home_rows)
    }

    override fun onRestart() {
        super.onRestart()
        if (currentStyle() != style) recreate()
    }

    private fun currentStyle(): String = "${ThemeManager.activityStyle(this)} ${TraditionalDisplay(this).enabled}"

    override fun onResume() {
        super.onResume()
        refreshRows()
    }

    private fun isImeEnabled(): Boolean {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager? ?: return false
        val serviceId = "$packageName/app.msime.android.core.MsimeInputService"
        val list: List<InputMethodInfo>? = imm.enabledInputMethodList
        if (list != null) {
            for (info in list) {
                if (serviceId == info.id) return true
            }
        }
        return false
    }

    private fun isImeSelected(): Boolean {
        val selected = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
            ?: return false
        return selected.startsWith("$packageName/")
    }

    private fun refreshRows() {
        rows.removeAllViews()
        val enabled = isImeEnabled()
        val selected = isImeSelected()
        rows.addView(
            Ui.row(
                this,
                R.drawable.ic_settings,
                (if (enabled) getString(R.string.home_done_mark) else "") + getString(R.string.home_enable),
                getString(if (enabled) R.string.home_enabled else R.string.home_enable_summary),
                Ui.chevron(this)
            ) { startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) }
        )
        rows.addView(
            Ui.row(
                this,
                R.drawable.ic_material_language,
                (if (selected) getString(R.string.home_done_mark) else "") + getString(R.string.home_select),
                getString(if (selected) R.string.home_selected else R.string.home_select_summary),
                Ui.chevron(this)
            ) {
                val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager?
                imm?.showInputMethodPicker()
            }
        )
        rows.addView(
            Ui.row(
                this,
                R.drawable.ic_settings,
                getString(R.string.home_settings),
                getString(R.string.home_settings_summary),
                Ui.chevron(this)
            ) { startActivity(Intent(this, SettingsActivity::class.java)) }
        )
        rows.addView(
            Ui.row(
                this,
                R.drawable.ic_clipboard,
                getString(R.string.home_dictionary),
                getString(R.string.home_dictionary_summary),
                Ui.chevron(this)
            ) { startActivity(Intent(this, DictionaryActivity::class.java)) }
        )
        rows.addView(
            Ui.row(
                this,
                R.drawable.ic_translate,
                getString(R.string.home_licenses),
                getString(R.string.home_licenses_summary),
                Ui.chevron(this)
            ) {
                MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.home_licenses)
                    .setMessage(R.string.home_licenses_message)
                    .setPositiveButton(R.string.home_close, null)
                    .show()
            }
        )
        TraditionalDisplay(this).apply(findViewById(android.R.id.content))
    }
}
