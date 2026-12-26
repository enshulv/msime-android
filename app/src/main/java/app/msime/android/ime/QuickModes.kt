/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import app.msime.android.R
import app.msime.android.core.MenuPanel
import app.msime.android.core.MsimeEngine
import app.msime.android.data.SourceUse
import app.msime.android.data.usedAs
import app.msime.android.engine.activeMode
import app.msime.android.engine.availableModes
import app.msime.android.engine.enterMode
import app.msime.android.engine.listingOpen
import app.msime.android.keyboard.KeyboardLayout
import app.msime.android.keyboard.KeyboardLayouts

class QuickModes(
    private val engine: () -> MsimeEngine?,
    private val inputMode: () -> Int,
    private val relayout: () -> Unit,
    private val hardware: () -> HardwareInput,
    private val entered: () -> Unit,
    private val listed: () -> Unit,
    private val remember: (text: String) -> Unit,
    private val text: (Int) -> String
) : KeyboardFeature {
    private val state = QuickModeState()
    private var shown: ModeKeyboard? = null
    private var recordable = emptySet<String>()
    private var listing = false

    private val chinese get() = inputMode() == MsimeEngine.MODE_CHINESE
    private val japanese get() = inputMode() == MsimeEngine.MODE_JAPANESE

    override fun viewUpdated() {
        collectRecordable()
        expandNewListing()
        val next = keyboard()
        if (next == shown) return
        shown = next
        relayout()
    }

    fun layout(): KeyboardLayout? = when (keyboard()) {
        ModeKeyboard.LETTERS -> KeyboardLayout.QWERTY
        ModeKeyboard.DATE_TIME -> KeyboardLayout.DATE_TIME
        ModeKeyboard.NUMBERS -> KeyboardLayout.NUMBERS
        null -> null
    }

    fun showLetters() {
        state.showLetters()
        viewUpdated()
    }

    fun swipedCode(key: KeyboardLayouts.Key, action: Int): Char? {
        val swiped = action == KeyboardLayouts.ACTION_SWIPE_UP || action == KeyboardLayouts.ACTION_SWIPE_DOWN
        return if (swiped) QuickModeState.codeFor(activeMode(), key.subLabel) else null
    }

    fun committed(text: String) {
        if (text !in recordable) return
        recordable = emptySet()
        remember(text)
    }

    private fun collectRecordable() {
        val composing = engine()?.takeIf { it.composing() } ?: return
        recordable = if (QuickMode.of(composing.activeMode())?.recording == Recording.RECENT) {
            composing.candidates().filter { it.source.usedAs(SourceUse.RECENT) }.map { it.text }.toSet()
        } else {
            emptySet()
        }
    }

    private fun expandNewListing() {
        val open = engine()?.listingOpen() == true
        if (open == listing) return
        listing = open
        if (open) listed()
    }

    fun menuItem(menu: MenuPanel): MenuPanel.Item? {
        if (offered().isEmpty()) return null
        return MenuPanel.Item(text(R.string.quick_modes), text(R.string.quick_modes_hint)) { showModes(menu) }
    }

    private fun offered(): String {
        val idle = engine()?.takeUnless { it.composing() } ?: return ""
        return if (chinese || japanese) idle.availableModes() else ""
    }

    private fun showModes(menu: MenuPanel) {
        hardware().softKey()
        val items = offered().mapNotNull { letter ->
            val mode = QuickMode.of(letter) ?: return@mapNotNull null
            val title = text(if (japanese) mode.japaneseTitle else mode.title)
            MenuPanel.Item("$title $letter", text(mode.example)) { enter(letter) }
        }
        menu.setItems(ArrayList(items))
    }

    private fun enter(letter: Char) {
        hardware().softKey()
        if (engine()?.enterMode(letter) != true) return
        state.enteredFromMenu(letter)
        entered()
    }

    private fun activeMode(): Char? = engine()?.takeIf { it.composing() }?.activeMode()

    private fun keyboard(): ModeKeyboard? {
        val mode = activeMode()
        return state.keyboard(mode, mode?.let { engine()?.preedit() }.orEmpty())
    }
}
