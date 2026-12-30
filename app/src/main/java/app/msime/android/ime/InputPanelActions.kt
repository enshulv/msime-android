/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import app.msime.android.keyboard.KeyboardLayouts
import app.msime.android.panels.KeyboardPanel

class InputPanelActions(
    private val input: () -> InputController,
    private val update: () -> Unit,
    private val hide: () -> Unit,
    private val letters: () -> Unit = {}
) : KeyboardPanel.Actions {
    override fun refresh() = update()

    override fun commit(text: String) = input().picked(text)

    override fun close() {
        hide()
        update()
    }

    override fun returnToLetters() {
        hide()
        letters()
    }

    override fun delete() = input().delete(KeyboardLayouts.ACTION_TAP)

    override fun punctuate(ascii: Char) = input().punctuation(ascii)

    override fun space() = input().space()

    override fun enter() = input().enter()

    override fun paste(text: String) = input().paste(text)
}
