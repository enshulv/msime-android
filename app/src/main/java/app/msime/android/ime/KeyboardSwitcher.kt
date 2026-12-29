/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.content.Context
import android.graphics.drawable.Drawable
import app.msime.android.R
import app.msime.android.core.MenuPanel
import app.msime.android.core.MsimeEngine
import app.msime.android.panels.KeyboardSketch
import app.msime.android.panels.ToolDrawable
import app.msime.android.panels.ToolIcon
import app.msime.android.settings.ChineseScheme
import app.msime.android.settings.LocalizedCatalog
import app.msime.android.settings.SettingControl
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore

enum class KeyboardOption(val type: Int, val scheme: ChineseScheme?) {
    FULL(SettingsStore.KEYBOARD_26, ChineseScheme.QUANPIN),
    NINE(SettingsStore.KEYBOARD_9, null),
    FOURTEEN(SettingsStore.KEYBOARD_14, null),
    EIGHTEEN(SettingsStore.KEYBOARD_18, null),
    SHUANGPIN(SettingsStore.KEYBOARD_26, ChineseScheme.SHUANGPIN),
    WUBI(SettingsStore.KEYBOARD_26, ChineseScheme.WUBI),
    ZHUYIN(SettingsStore.KEYBOARD_26, ChineseScheme.ZHUYIN);

    companion object {
        fun chosen(settings: SettingsStore): KeyboardOption {
            val type = settings.keyboardType()
            val scheme = settings.chosenScheme() ?: ChineseScheme.QUANPIN
            return entries.firstOrNull { it.type == type && (it.scheme == null || it.scheme == scheme) } ?: FULL
        }
    }
}

private val chineseOnly = setOf(KeyboardOption.SHUANGPIN, KeyboardOption.WUBI, KeyboardOption.ZHUYIN)

class KeyboardSwitcher(
    private val context: Context,
    private val settings: SettingsStore,
    private val languages: LanguageState,
    private val panels: PanelHost,
    private val input: () -> InputController,
    private val hardware: () -> HardwareInput,
    private val preferences: () -> SettingsApplication,
    private val screen: () -> KeyboardScreen
) {
    fun items(): List<MenuPanel.Item> {
        val themed = screen().themed ?: context
        val chosen = KeyboardOption.chosen(settings)
        val keyboards = KeyboardOption.entries.map { option ->
            val name = name(option)
            MenuPanel.Item(
                name,
                null,
                drawing = drawing(themed, option),
                chosen = option == chosen
            ) { switchTo(option) }
        }
        val handwriting = panels.available.filterIsInstance<HandwritingFeature>().map { panel ->
            MenuPanel.Item(panel.title, null, panel.icon) { screen().openSurface(Surface.Custom(panel)) }
        }
        return keyboards + handwriting
    }

    private fun switchTo(option: KeyboardOption) {
        hardware().softKey()
        input().disarm()
        input().leaveForSwitch()
        if (needsChinese(option)) languages.choose(MsimeEngine.MODE_CHINESE)
        settings.setKeyboardType(option.type)
        option.scheme?.let { settings.setChineseScheme(it.stored) }
        screen().closePanels()
        preferences().apply()
        screen().applyKeyboardLayout()
        screen().update()
    }

    private fun needsChinese(option: KeyboardOption): Boolean = when (languages.mode) {
        MsimeEngine.MODE_JAPANESE -> true
        MsimeEngine.MODE_ENGLISH -> option in chineseOnly
        else -> false
    }

    private fun name(option: KeyboardOption): String = when (option) {
        KeyboardOption.FULL, KeyboardOption.NINE, KeyboardOption.FOURTEEN, KeyboardOption.EIGHTEEN ->
            label(SettingKeys.AndroidKeyboardType.KEY, option.type)

        KeyboardOption.SHUANGPIN -> label(SettingKeys.InputShuangpinSchema.KEY, settings.shuangpinScheme())

        KeyboardOption.WUBI, KeyboardOption.ZHUYIN ->
            label(SettingKeys.InputSchema.KEY, checkNotNull(option.scheme).stored)
    }

    private fun label(key: String, index: Int): String {
        val control = LocalizedCatalog.entries(context).first { it.key == key }.control
        val labels = (control as SettingControl.Choice).labels
        return labels.getOrElse(index) { labels.first() }
    }

    private fun drawing(themed: Context, option: KeyboardOption): Drawable = when (option) {
        KeyboardOption.FULL -> KeyboardSketch(themed, listOf(10, 9, 7))
        KeyboardOption.NINE -> KeyboardSketch(themed, listOf(3, 3, 3))
        KeyboardOption.FOURTEEN -> KeyboardSketch(themed, listOf(5, 5, 4))
        KeyboardOption.EIGHTEEN -> KeyboardSketch(themed, listOf(7, 6, 5))
        KeyboardOption.SHUANGPIN -> ToolDrawable(themed, ToolIcon.Glyph(R.string.keyboard_glyph_shuangpin))
        KeyboardOption.WUBI -> ToolDrawable(themed, ToolIcon.Glyph(R.string.keyboard_glyph_wubi))
        KeyboardOption.ZHUYIN -> ToolDrawable(themed, ToolIcon.Glyph(R.string.keyboard_glyph_zhuyin))
    }
}
