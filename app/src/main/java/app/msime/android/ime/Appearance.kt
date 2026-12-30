/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.content.res.Configuration
import android.view.View
import app.msime.android.settings.SettingsStore
import app.msime.android.skin.SkinDesign
import app.msime.android.theme.Fonts
import app.msime.android.theme.ThemeManager

internal data class Appearance(
    private val root: View,
    private val configuration: Configuration,
    private val settings: Map<String, Any?>,
    private val seed: Int,
    private val skin: SkinDesign?,
    private val fonts: List<String>
)

internal fun appearanceOf(root: View, settings: SettingsStore): Appearance {
    val context = root.context
    return Appearance(
        root,
        Configuration(context.resources.configuration),
        HashMap(settings.raw().all),
        ThemeManager.seed(context),
        ThemeManager.keyboardSkin(context),
        Fonts.library(context).stamp()
    )
}
