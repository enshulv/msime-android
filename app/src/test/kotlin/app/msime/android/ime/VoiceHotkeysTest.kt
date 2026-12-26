/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.view.KeyEvent
import app.msime.android.settings.SettingsStore
import app.msime.android.testing.FakeContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceHotkeysTest {
    private class Recorder : VoiceHotkeys.Target {
        override var available = true
        override var recording = false
        override var spaceLocks = true
        var refuses = false
        val calls = mutableListOf<String>()

        private fun call(name: String, active: Boolean) {
            calls.add(name)
            recording = active
        }

        override fun hold() = call("hold", !refuses)
        override fun release() = call("release", false)
        override fun toggle() = call("toggle", !recording)
        override fun lock() = call("lock", true)
        override fun cancel() = call("cancel", false)
    }

    private val settings = SettingsStore(FakeContext())
    private val voice = Recorder()
    private val hotkeys = VoiceHotkeys(voice, settings)

    private val rightAlt = KeyEvent.KEYCODE_ALT_RIGHT
    private val rightCtrl = KeyEvent.KEYCODE_CTRL_RIGHT
    private val leftCtrl = KeyEvent.KEYCODE_CTRL_LEFT
    private val meta = KeyEvent.KEYCODE_META_LEFT
    private val space = KeyEvent.KEYCODE_SPACE
    private val escape = KeyEvent.KEYCODE_ESCAPE
    private val f9 = KeyEvent.KEYCODE_F9

    private fun down(code: Int, ctrl: Boolean = false, meta: Boolean = false, repeat: Int = 0) =
        hotkeys.down(Stroke(code, ctrl = ctrl, meta = meta, repeat = repeat))

    private fun up(code: Int) = hotkeys.up(code)

    private fun called(): List<String> = voice.calls.toList().also { voice.calls.clear() }

    private fun on(key: String) = settings.setBool(key, true)

    private fun off(key: String) = settings.setBool(key, false)

    @Test
    fun holdingRightAltRecordsUntilItIsReleased() {
        assertTrue(down(rightAlt))
        assertTrue(down(rightAlt, repeat = 1))
        assertEquals(listOf("hold"), called())
        assertTrue(up(rightAlt))
        assertEquals(listOf("release"), called())
        assertFalse(up(rightAlt))
    }

    @Test
    fun leftAltIsNotAShortcut() {
        assertFalse(down(KeyEvent.KEYCODE_ALT_LEFT))
        assertEquals(emptyList<String>(), called())
    }

    @Test
    fun controlF9StartsAndEndsARecording() {
        assertTrue(down(f9, ctrl = true))
        assertTrue(down(f9, ctrl = true, repeat = 1))
        assertTrue(up(f9))
        assertTrue(down(f9, ctrl = true))
        assertTrue(up(f9))
        assertEquals(listOf("toggle", "toggle"), called())
        assertFalse(down(f9))
    }

    @Test
    fun controlWithMetaIsOffUntilTurnedOn() {
        assertFalse(down(leftCtrl, ctrl = true))
        assertFalse(down(meta, ctrl = true, meta = true))
        up(meta)
        up(leftCtrl)
        assertEquals(emptyList<String>(), called())
        on("voice_input.hotkey_ctrl_win")
        assertFalse(down(leftCtrl, ctrl = true))
        assertTrue(down(meta, ctrl = true, meta = true))
        assertTrue(up(meta))
        assertFalse(up(leftCtrl))
        assertEquals(listOf("hold", "release"), called())
    }

    @Test
    fun releasingEitherKeyOfACombinationEndsTheRecording() {
        on("voice_input.hotkey_ctrl_win")
        down(meta, meta = true)
        assertTrue(down(leftCtrl, ctrl = true, meta = true))
        up(meta)
        assertEquals(listOf("hold", "release"), called())
        assertTrue(up(leftCtrl))
        assertEquals(emptyList<String>(), called())
    }

    @Test
    fun rightControlWithRightAltNeedsItsOwnSwitchWhenRightAltIsOff() {
        off("voice_input.hotkey_ralt")
        down(rightCtrl, ctrl = true)
        assertFalse(down(rightAlt, ctrl = true))
        up(rightAlt)
        up(rightCtrl)
        on("voice_input.hotkey_rctrl_ralt")
        down(leftCtrl, ctrl = true)
        assertFalse(down(rightAlt, ctrl = true))
        up(rightAlt)
        up(leftCtrl)
        down(rightCtrl, ctrl = true)
        assertTrue(down(rightAlt, ctrl = true))
        up(rightAlt)
        assertEquals(listOf("hold", "release"), called())
    }

    @Test
    fun spaceLocksAHeldRecordingAndTheCombinationEndsItLater() {
        down(rightAlt)
        assertTrue(down(space))
        assertTrue(up(space))
        assertTrue(up(rightAlt))
        assertEquals(listOf("hold", "lock"), called())
        assertFalse(down(space))
        up(space)
        assertTrue(down(rightAlt))
        assertTrue(up(rightAlt))
        assertEquals(listOf("release"), called())
    }

    @Test
    fun spaceStaysAnOrdinaryKeyWhenLockingIsOff() {
        voice.spaceLocks = false
        down(rightAlt)
        assertFalse(down(space))
        assertEquals(listOf("hold"), called())
    }

    @Test
    fun aLockThatEndedElsewhereDoesNotEatTheNextPress() {
        down(rightAlt)
        down(space)
        up(space)
        up(rightAlt)
        voice.recording = false
        called()
        down(rightAlt)
        assertEquals(listOf("hold"), called())
    }

    @Test
    fun escapeCancelsARecordingAndNothingElse() {
        assertFalse(down(escape))
        up(escape)
        voice.recording = true
        assertTrue(down(escape))
        assertTrue(up(escape))
        assertEquals(listOf("cancel"), called())
    }

    @Test
    fun nothingIsTakenWhileVoiceIsUnavailable() {
        voice.available = false
        assertFalse(down(rightAlt))
        assertFalse(down(f9, ctrl = true))
        assertEquals(emptyList<String>(), called())
    }

    @Test
    fun resettingForgetsHeldKeys() {
        down(rightAlt)
        hotkeys.reset()
        called()
        assertFalse(up(rightAlt))
        assertEquals(emptyList<String>(), called())
    }

    @Test
    fun aHoldThatStartsNoRecordingDoesNotStickWhenItsReleaseIsLost() {
        voice.refuses = true
        assertTrue(down(rightAlt))
        voice.refuses = false
        assertTrue(down(rightAlt))
        assertEquals(listOf("hold", "hold"), called())
    }

    @Test
    fun lettingGoEndsAHeldRecordingAndOnlyThat() {
        down(rightAlt)
        hotkeys.letGo()
        hotkeys.letGo()
        assertEquals(listOf("hold", "release"), called())
        down(f9, ctrl = true)
        hotkeys.letGo()
        assertEquals(listOf("toggle"), called())
    }
}
