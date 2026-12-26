/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.content.Context
import app.msime.android.core.AssetInstaller
import app.msime.android.core.MsimeEngine
import app.msime.android.data.BundledDictionaries
import app.msime.android.data.QuickPhraseLoader
import app.msime.android.settings.SettingsStore

class EngineStartup(
    private val context: Context,
    private val settings: SettingsStore,
    private val japanese: JapaneseSupport
) {
    fun load(target: MsimeEngine) {
        BundledDictionaries.open(target, context)
        target.importUserDictionary(AssetInstaller.userDictFile(context).absolutePath)
        BundledDictionaries.loadZhuyin(target, context)
        japanese.load(target)
        QuickPhraseLoader(
            { settings.getString(SettingsStore.K_QUICK_PHRASES, "") },
            target::importQuickPhrases,
            { settings.setString(SettingsStore.K_QUICK_PHRASES, null) }
        ).load()
    }
}
