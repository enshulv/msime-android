/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import app.msime.android.core.MenuPanel
import app.msime.android.core.MsimeEngine
import app.msime.android.engine.activeMode
import app.msime.android.engine.availableModes
import app.msime.android.engine.enterMode
import app.msime.android.keyboard.KeyboardLayout
import app.msime.android.keyboard.KeyboardLayouts

class QuickModes(
    private val engine: () -> MsimeEngine?,
    private val inputMode: () -> Int,
    private val relayout: () -> Unit,
    private val restoreScreenKeyboard: () -> Unit,
    private val entered: () -> Unit
) : KeyboardFeature {
    private val state = QuickModeState()
    private var shown: ModeKeyboard? = null

    override fun viewUpdated() {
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

    fun menuItem(menu: MenuPanel): MenuPanel.Item? {
        if (offered().isEmpty()) return null
        return MenuPanel.Item("快捷模式", "日期 · 拆字 · 符号 · 算式…") { showModes(menu) }
    }

    private fun offered(): String =
        if (inputMode() == MsimeEngine.MODE_CHINESE) engine()?.availableModes().orEmpty() else ""

    private fun showModes(menu: MenuPanel) {
        restoreScreenKeyboard()
        val items = offered().mapNotNull { letter ->
            val (title, example) = TITLES[letter] ?: return@mapNotNull null
            MenuPanel.Item("$title $letter", example) { enter(letter) }
        }
        menu.setItems(ArrayList(items))
    }

    private fun enter(letter: Char) {
        restoreScreenKeyboard()
        if (engine()?.enterMode(letter) != true) return
        state.enteredFromMenu(letter)
        entered()
    }

    private fun activeMode(): Char? = engine()?.takeIf { it.composing() }?.activeMode()

    private fun keyboard(): ModeKeyboard? {
        val mode = activeMode()
        return state.keyboard(mode, mode?.let { engine()?.preedit() }.orEmpty())
    }

    private companion object {
        val TITLES = mapOf(
            'T' to ("日期时间" to "例 Trq、T12/25"),
            'U' to ("拆字" to "例 Uririri → 晶"),
            'E' to ("Emoji" to "例 Exiaolian"),
            'M' to ("颜文字" to "例 Mhaixiu"),
            'S' to ("符号" to "例 Sxl → α"),
            'J' to ("超级简拼" to "例 Jvg → 中国"),
            'Y' to ("临时英文" to "例 Yhello"),
            'R' to ("临时日语" to "例 Rka → か"),
            'V' to ("数字与算式" to "例 V123")
        )
    }
}
