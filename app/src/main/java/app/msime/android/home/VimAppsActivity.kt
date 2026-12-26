/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.home

import android.os.Bundle
import android.text.InputType
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import app.msime.android.R
import app.msime.android.settings.SettingsStore
import app.msime.android.theme.ThemeManager
import app.msime.android.theme.Ui
import app.msime.android.theme.pageContent
import java.util.concurrent.Executors

class VimAppsActivity : AppCompatActivity() {
    private lateinit var list: VimAppList
    private lateinit var rows: LinearLayout
    private var names = emptyMap<String, String>()
    private val loading = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.applyToActivity(this)
        super.onCreate(savedInstanceState)
        list = VimAppList(SettingsStore(this))
        rows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val input = EditText(this).apply {
            setHint(R.string.vim_apps_package_hint)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        }
        val add = Ui.button(this, getString(R.string.vim_apps_add), false)
        add.setOnClickListener {
            if (list.add(input.text.toString())) {
                input.text.clear()
                refresh()
            } else {
                Toast.makeText(this, R.string.vim_apps_invalid, Toast.LENGTH_SHORT).show()
            }
        }
        with(pageContent(getString(R.string.vim_apps_title))) {
            addView(Ui.sectionHeader(context, getString(R.string.vim_apps_summary)))
            addView(input)
            addView(add)
            addView(rows)
        }
        refresh()
        loading.submit {
            val found = launchableApps(packageManager)
            runOnUiThread {
                if (!isDestroyed) {
                    names = found
                    refresh()
                }
            }
        }
    }

    override fun onDestroy() {
        loading.shutdownNow()
        super.onDestroy()
    }

    private fun refresh() {
        rows.removeAllViews()
        for ((app, checked) in list.rows(names.keys.toList())) {
            val label = names[app] ?: app
            rows.addView(
                Ui.switchRow(this, label, app.takeIf { it != label }, checked) { list.set(app, it) }
            )
        }
    }
}
