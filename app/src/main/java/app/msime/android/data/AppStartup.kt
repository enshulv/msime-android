/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.data

import android.app.Application
import app.msime.android.core.AssetInstaller
import app.msime.android.data.backup.BackupScratch
import app.msime.android.engine.loadTraditionalText
import app.msime.android.settings.ScriptDisplay
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.migrateHelpcodeSettings
import java.util.Locale

open class AppStartup : Application() {
    override fun onCreate() {
        super.onCreate()
        BackupScratch(cacheDir).clear()
        migrateHelpcodeSettings(SettingsStore(this).raw())
        ScriptDisplay.loader = {
            AssetInstaller.installIfNeeded(this)
            loadTraditionalText(AssetInstaller.conversionDir(this).absolutePath, Locale.getDefault().country)
        }
    }
}
