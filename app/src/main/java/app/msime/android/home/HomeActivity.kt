/*
 * SPDX-License-Identifier: LGPL-2.1-or-later AND GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 * Setup checklist layout adapted from fcitx5-android ui/setup/SetupFragment.kt.
 */
package app.msime.android.home

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import app.msime.android.R
import app.msime.android.community.CommunityActivity
import app.msime.android.dictionary.DictionaryActivity
import app.msime.android.settings.HomeHints
import app.msime.android.settings.SettingPage
import app.msime.android.settings.SettingsActivity
import app.msime.android.settings.ui.RestylingActivity
import app.msime.android.settings.ui.TraditionalDisplay
import app.msime.android.theme.Ui
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton

private const val STATE_AWAITING_ENABLE = "awaiting_enable"

class HomeActivity : RestylingActivity() {
    private lateinit var notices: LinearLayout
    private lateinit var legacy: LinearLayout
    private lateinit var setupLegacy: LinearLayout
    private val hints by lazy { HomeHints(this) }
    private val display by lazy { TraditionalDisplay(this) }
    private val lookAgain = Runnable { refresh() }
    private var shown: SetupState? = null
    private var awaitingEnable = false
    private var watching: AutoCloseable? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_home)
        awaitingEnable = savedInstanceState?.getBoolean(STATE_AWAITING_ENABLE) == true
        notices = findViewById(R.id.home_notices)
        legacy = findViewById(R.id.home_legacy)
        setupLegacy = findViewById(R.id.setup_legacy)
        findViewById<MaterialToolbar>(R.id.toolbar).setTitle(R.string.app_name)
        findViewById<MaterialButton>(R.id.setup_button).setOnClickListener { advanceSetup() }
        findViewById<View>(R.id.swipe_hint_close).setOnClickListener { hints.swipeHintDone() }
        addPages(findViewById(R.id.home_rows))
    }

    override fun onStart() {
        super.onStart()
        watching = hints.observeSwipeHint(::showHint)
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) return
        if (setupState() != shown) refresh()
        if (shown == SetupState.READY) tryOut()
        if (awaitingEnable) {
            awaitingEnable = false
            if (shown == SetupState.NOT_CURRENT) pickKeyboard()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_AWAITING_ENABLE, awaitingEnable)
    }

    override fun onPause() {
        notices.removeCallbacks(lookAgain)
        super.onPause()
    }

    override fun onStop() {
        watching?.close()
        watching = null
        super.onStop()
    }

    private fun advanceSetup() {
        if (setupState() == SetupState.NOT_ENABLED) {
            awaitingEnable = true
            openKeyboardList()
        } else {
            pickKeyboard()
        }
    }

    private fun refresh() {
        val state = setupState()
        shown = state
        val ready = state == SetupState.READY
        findViewById<View>(R.id.toolbar).visibility = if (ready) View.VISIBLE else View.GONE
        findViewById<View>(R.id.setup_page).visibility = if (ready) View.GONE else View.VISIBLE
        findViewById<View>(R.id.ready_page).visibility = if (ready) View.VISIBLE else View.GONE
        findViewById<MaterialButton>(R.id.setup_button).setText(
            if (state == SetupState.NOT_ENABLED) R.string.home_enable else R.string.setup_switch
        )
        notices.removeCallbacks(lookAgain)
        notices.removeAllViews()
        if (ready) ReleasedNoticeCard(this, lookAgain).addTo(notices)
        legacy.removeAllViews()
        setupLegacy.removeAllViews()
        SingleEditionGuide(this, ::refresh).addTo(if (ready) legacy else setupLegacy)
        showHint()
        display.apply(findViewById(android.R.id.content))
    }

    private fun showHint() {
        findViewById<View>(R.id.swipe_hint).visibility = if (hints.showsSwipeHint()) View.VISIBLE else View.GONE
    }

    private fun tryOut() {
        if (!hints.takeFirstTry()) return
        val field = findViewById<EditText>(R.id.test_input)
        field.requestFocus()
        field.post {
            getSystemService(InputMethodManager::class.java)?.showSoftInput(field, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    private fun addPages(rows: LinearLayout) {
        page(rows, R.string.home_appearance) { settings(SettingPage.APPEARANCE) }
        page(rows, R.string.home_typing) { settings(SettingPage.LANGUAGE) }
        page(rows, R.string.home_dictionary) { Intent(this, DictionaryActivity::class.java) }
        page(rows, R.string.home_community) { Intent(this, CommunityActivity::class.java) }
        page(rows, R.string.home_settings) { Intent(this, SettingsActivity::class.java) }
    }

    private fun settings(page: SettingPage): Intent =
        Intent(this, SettingsActivity::class.java).putExtra(SettingsActivity.EXTRA_PAGE, page.name)

    private fun page(rows: LinearLayout, title: Int, target: () -> Intent) {
        rows.addView(Ui.row(this, 0, getString(title), null, Ui.chevron(this)) { startActivity(target()) })
    }
}
