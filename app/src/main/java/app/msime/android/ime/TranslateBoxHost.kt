/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import app.msime.android.core.MenuPanel

class TranslateBoxHost(
    private val controller: () -> InputController,
    private val languages: LanguageState,
    private val screen: KeyboardScreen,
    private val preferences: () -> SettingsApplication,
    private val recovery: ClearRecovery,
    private val voice: VoiceHost,
    private val features: KeyboardFeatures
) : TranslateBox.Host {
    override val input: InputController get() = controller()

    override val mode: Int get() = languages.mode

    override fun targetChanging() = voice.targetChanging()

    override fun targetChanged() {
        recovery.take()
        preferences().applyEditor(screen.inputType)
        screen.applyKeyboardLayout()
        screen.update()
    }

    override fun enterChanged() = screen.showEnter()

    override fun choose(heading: Int, items: List<MenuPanel.Item>) = screen.openChoices(heading, items)

    override fun chosen() = screen.closePanels()

    override fun boxSelection(start: Int, end: Int, composingStart: Int, composingEnd: Int) =
        features.selectionChanged(start, end, composingStart, composingEnd)
}
