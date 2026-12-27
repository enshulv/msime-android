/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 * Setup checklist layout adapted from fcitx5-android ui/setup/SetupFragment.kt.
 */
package app.msime.android.home

import android.content.Intent
import android.os.Bundle
import android.widget.LinearLayout
import app.msime.android.R
import app.msime.android.community.CommunityActivity
import app.msime.android.dictionary.DictionaryActivity
import app.msime.android.settings.SettingsActivity
import app.msime.android.settings.ui.RestylingActivity
import app.msime.android.settings.ui.TraditionalDisplay
import app.msime.android.theme.Ui
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class HomeActivity : RestylingActivity() {
    private lateinit var rows: LinearLayout
    private lateinit var status: SetupStatus
    private val lookAgain = Runnable { refreshRows() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_home)

        val toolbar: MaterialToolbar = findViewById(R.id.toolbar)
        toolbar.setTitle(R.string.app_name)
        rows = findViewById(R.id.home_rows)
        status = SetupStatus(this, findViewById(R.id.setup_status), TraditionalDisplay(this)::apply)
    }

    override fun onResume() {
        super.onResume()
        refreshRows()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && setupState() != status.shown) refreshRows()
    }

    override fun onPause() {
        rows.removeCallbacks(lookAgain)
        super.onPause()
    }

    private fun refreshRows() {
        rows.removeAllViews()
        ReleasedNoticeCard(this, lookAgain).addTo(rows)
        SingleEditionGuide(this, ::refreshRows).addTo(rows)
        status.refresh()
        val enabled = status.shown != SetupState.NOT_ENABLED
        val selected = status.shown == SetupState.READY
        rows.addView(
            Ui.row(
                this,
                R.drawable.ic_settings,
                (if (enabled) getString(R.string.home_done_mark) else "") + getString(R.string.home_enable),
                getString(if (enabled) R.string.home_enabled else R.string.home_enable_summary),
                Ui.chevron(this)
            ) { openKeyboardList() }
        )
        rows.addView(
            Ui.row(
                this,
                R.drawable.ic_material_language,
                (if (selected) getString(R.string.home_done_mark) else "") + getString(R.string.home_select),
                getString(if (selected) R.string.home_selected else R.string.home_select_summary),
                Ui.chevron(this)
            ) { pickKeyboard() }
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
                R.drawable.ic_material_mood,
                getString(R.string.community_title),
                getString(R.string.community_summary),
                Ui.chevron(this)
            ) { startActivity(Intent(this, CommunityActivity::class.java)) }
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
