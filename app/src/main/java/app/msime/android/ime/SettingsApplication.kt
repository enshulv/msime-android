/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.content.Context
import android.inputmethodservice.InputMethodService
import app.msime.android.clipboard.ClipboardHistory
import app.msime.android.core.MsimeEngine
import app.msime.android.keyboard.KeySamplesInUse
import app.msime.android.privacy.PrivacyGate
import app.msime.android.settings.SettingsStore

fun clipboardHistory(context: Context, settings: SettingsStore): ClipboardHistory =
    ClipboardHistory(context).also { it.setLimit(settings.clipboardLimit()) }

class SettingsApplication(
    private val service: InputMethodService,
    private val settings: SettingsStore,
    private val configurator: EngineConfigurator,
    private val privacy: PrivacyGate,
    private val clipboard: ClipboardHistory,
    private val languages: LanguageState,
    private val engine: () -> MsimeEngine?,
    private val screen: KeyboardScreen
) {
    private val keySounds = PackKeySounds(service, { privacy.sensitive })

    fun release() {
        if (KeySamplesInUse.current === keySounds) KeySamplesInUse.current = null
        keySounds.release()
    }

    fun apply() {
        keySounds.refresh()
        KeySamplesInUse.current = keySounds
        val engine = engine() ?: return
        screen.readLayoutChoice()
        configurator.apply(engine, screen.keyboardType)
        applyEditor(service.currentInputEditorInfo?.inputType ?: 0)
        clipboard.setLimit(settings.clipboardLimit())
        applyMode()
        screen.restyleIfChanged()
    }

    fun reapply() {
        configurator.forgetLoaded()
        apply()
    }

    fun applyEditor(inputType: Int) = configurator.applyEditor(engine(), privacy.permit(), inputType)

    fun applyMode() {
        engine()?.writeMode(languages.refresh())
        screen.showLanguage()
    }
}
