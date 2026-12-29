/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import app.msime.android.R
import app.msime.android.core.MsimeEngine
import app.msime.android.settings.CustomSchemeChoice
import app.msime.android.settings.SettingCatalog
import app.msime.android.settings.SettingControl
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore

fun modeName(mode: Int): Int = when (mode) {
    MsimeEngine.MODE_CHINESE -> R.string.mode_chinese
    MsimeEngine.MODE_JAPANESE -> R.string.mode_japanese
    else -> R.string.mode_english
}

fun languageBadge(mode: Int): String = when (mode) {
    MsimeEngine.MODE_CHINESE -> "中"
    MsimeEngine.MODE_JAPANESE -> "日"
    else -> "En"
}

fun spaceLabel(mode: Int): String = when (mode) {
    MsimeEngine.MODE_CHINESE -> "拼音"
    MsimeEngine.MODE_JAPANESE -> "日本語"
    else -> "English"
}

fun otherLanguageBadge(mode: Int): String? = when (mode) {
    MsimeEngine.MODE_CHINESE -> languageBadge(MsimeEngine.MODE_ENGLISH)
    MsimeEngine.MODE_JAPANESE -> null
    else -> languageBadge(MsimeEngine.MODE_CHINESE)
}

class SpaceName(val full: String, val short: String = full)

fun spaceName(mode: Int, settings: SettingsStore): SpaceName {
    if (mode != MsimeEngine.MODE_CHINESE) return SpaceName(spaceLabel(mode))
    val option = KeyboardOption.chosen(settings)
    val scheme = option.scheme ?: return SpaceName(spaceLabel(mode))
    if (option == KeyboardOption.FULL) return SpaceName(spaceLabel(mode))
    val family = choiceLabel(SettingKeys.InputSchema.KEY, scheme.stored)
    if (option != KeyboardOption.SHUANGPIN) return SpaceName(family)
    if (CustomSchemeChoice(settings).customLayout() != null) return SpaceName(family)
    return SpaceName(choiceLabel(SettingKeys.InputShuangpinSchema.KEY, settings.shuangpinScheme()), family)
}

private fun choiceLabel(key: String, index: Int): String {
    val control = SettingCatalog.entries.first { it.key == key }.control
    val labels = (control as SettingControl.Choice).labels
    return labels.getOrElse(index) { labels.first() }
}
