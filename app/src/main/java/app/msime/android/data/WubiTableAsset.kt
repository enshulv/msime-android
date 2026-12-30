/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.data

import android.content.Context
import app.msime.android.settings.SettingAsset
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.WUBI_TABLE_ASSET
import app.msime.android.settings.read

class WubiTableAsset : SettingAsset {
    override val name: String = WUBI_TABLE_ASSET

    override fun installed(context: Context): Boolean = WubiTables(context.filesDir)
        .available(BundledDictionaries.wubiVersion(SettingsStore(context).read(SettingKeys.InputWubiSchema)))
}
