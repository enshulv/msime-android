/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.view.KeyEvent
import app.msime.android.settings.BooleanSetting
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.read

class VoiceHotkeys(private val target: Target, private val settings: SettingsStore) {
    interface Target {
        val available: Boolean
        val recording: Boolean
        val spaceLocks: Boolean

        fun hold()
        fun release()
        fun toggle()
        fun lock()
        fun cancel()
    }

    private val down = mutableSetOf<Int>()
    private val taken = mutableSetOf<Int>()
    private var holding: Set<Int> = emptySet()
    private var locked = false

    fun reset() {
        down.clear()
        taken.clear()
        holding = emptySet()
        locked = false
    }

    fun down(stroke: Stroke): Boolean {
        val code = stroke.keyCode
        down.add(code)
        if (code in taken && stroke.repeat > 0) return true
        if (!target.available || stroke.repeat > 0) return false
        val handled = press(stroke)
        if (handled) taken.add(code)
        return handled
    }

    fun up(keyCode: Int): Boolean {
        down.remove(keyCode)
        if (keyCode in holding) letGo()
        return taken.remove(keyCode)
    }

    fun letGo() {
        if (holding.isEmpty()) return
        holding = emptySet()
        target.release()
    }

    private fun press(stroke: Stroke): Boolean {
        val code = stroke.keyCode
        if (locked && !target.recording) locked = false
        if (code == KeyEvent.KEYCODE_ESCAPE && target.recording) {
            holding = emptySet()
            locked = false
            target.cancel()
            return true
        }
        if (code == KeyEvent.KEYCODE_SPACE && holding.isNotEmpty() && target.spaceLocks) {
            holding = emptySet()
            locked = true
            target.lock()
            return true
        }
        if (code == KeyEvent.KEYCODE_F9 && stroke.ctrl && enabled(SettingKeys.VoiceInputHotkeyCtrlF9)) {
            holding = emptySet()
            locked = false
            target.toggle()
            return true
        }
        val combination = combination(code) ?: return false
        if (locked) {
            locked = false
            target.release()
        } else if (holding.isEmpty()) {
            target.hold()
            holding = combination.takeIf { target.recording }.orEmpty()
        }
        return true
    }

    private fun combination(code: Int): Set<Int>? {
        if (code == KeyEvent.KEYCODE_ALT_RIGHT) {
            if (KeyEvent.KEYCODE_CTRL_RIGHT in down &&
                enabled(SettingKeys.VoiceInputHotkeyRctrlRalt)
            ) {
                return setOf(code, KeyEvent.KEYCODE_CTRL_RIGHT)
            }
            val alone = enabled(SettingKeys.VoiceInputHotkeyRalt)
            return setOf(code).takeIf { alone }
        }
        val other = when (code) {
            in CONTROLS -> down.firstOrNull { it in METAS }
            in METAS -> down.firstOrNull { it in CONTROLS }
            else -> null
        } ?: return null
        val enabled = enabled(SettingKeys.VoiceInputHotkeyCtrlWin)
        return setOf(code, other).takeIf { enabled }
    }

    private fun enabled(setting: BooleanSetting) = settings.read(setting)

    private companion object {
        val CONTROLS = setOf(KeyEvent.KEYCODE_CTRL_LEFT, KeyEvent.KEYCODE_CTRL_RIGHT)
        val METAS = setOf(KeyEvent.KEYCODE_META_LEFT, KeyEvent.KEYCODE_META_RIGHT)
    }
}
