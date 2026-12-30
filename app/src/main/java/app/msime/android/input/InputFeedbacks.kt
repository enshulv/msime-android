/*
 * SPDX-License-Identifier: LGPL-2.1-or-later AND GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2021-2023 Fcitx5 for Android Contributors
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 *
 * Ported from fcitx5-android data/InputFeedbacks.kt (Java rewrite).
 */
package app.msime.android.input

import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View
import app.msime.android.keyboard.KeySamplesInUse
import app.msime.android.keyboard.SoundEffect
import app.msime.android.settings.SettingsStore

object InputFeedbacks {
    @Volatile
    private var settings: SettingsStore? = null

    @Volatile
    private var systemSoundEffects = false

    @Volatile
    private var systemHapticFeedback = false

    fun init(context: Context) {
        settings = SettingsStore(context)
        syncSystemPrefs(context)
    }

    @Suppress("DEPRECATION")
    fun syncSystemPrefs(context: Context) {
        systemSoundEffects = try {
            Settings.System.getInt(context.contentResolver, Settings.System.SOUND_EFFECTS_ENABLED, 1) == 1
        } catch (ignored: Exception) {
            true
        }
        systemHapticFeedback = try {
            Settings.System.getInt(context.contentResolver, Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) == 1
        } catch (ignored: Exception) {
            true
        }
    }

    fun longPressVibrates(): Boolean = settings?.let(::hapticsOn) == true

    private fun hapticsOn(s: SettingsStore): Boolean {
        val mode = s.hapticMode()
        if (mode == SettingsStore.FEEDBACK_DISABLED) return false
        return mode != SettingsStore.FEEDBACK_FOLLOW_SYSTEM || systemHapticFeedback
    }

    fun haptic(view: View?, longPress: Boolean) {
        val s = settings ?: return
        val duration = if (longPress) s.vibrateLongMs() else s.vibrateMs()
        val constant = if (longPress) HapticFeedbackConstants.LONG_PRESS else HapticFeedbackConstants.KEYBOARD_TAP
        vibrate(view, s, duration, constant)
    }

    fun cursorTick(view: View?): Int {
        val s = settings ?: return 0
        val duration = s.vibrateMs()
        vibrate(view, s, duration, HapticFeedbackConstants.TEXT_HANDLE_MOVE)
        return duration
    }

    @Suppress("DEPRECATION")
    private fun vibrate(view: View?, s: SettingsStore, duration: Int, constant: Int) {
        if (view == null || !hapticsOn(s)) return
        val mode = s.hapticMode()

        val context = view.context
        val amplitude = s.vibrateAmplitude()

        if (duration > 0) {
            val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator?
            if (vibrator == null || !vibrator.hasVibrator()) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && amplitude != 0) {
                vibrator.vibrate(VibrationEffect.createOneShot(duration.toLong(), amplitude))
            } else {
                vibrator.vibrate(VibrationEffect.createOneShot(duration.toLong(), VibrationEffect.DEFAULT_AMPLITUDE))
            }
        } else {
            var flags = HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING
            if (mode == SettingsStore.FEEDBACK_ENABLED) {
                flags = flags or HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING
            }
            view.performHapticFeedback(constant, flags)
        }
    }

    fun sound(context: Context?, effect: SoundEffect) {
        val s = settings
        if (s == null || context == null) return
        val mode = s.soundMode()
        if (mode == SettingsStore.FEEDBACK_DISABLED) return
        if (mode == SettingsStore.FEEDBACK_FOLLOW_SYSTEM && !systemSoundEffects) return
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager? ?: return
        val fx = when (effect) {
            SoundEffect.SPACE_BAR -> AudioManager.FX_KEYPRESS_SPACEBAR
            SoundEffect.DELETE -> AudioManager.FX_KEYPRESS_DELETE
            SoundEffect.RETURN -> AudioManager.FX_KEYPRESS_RETURN
            SoundEffect.STANDARD -> AudioManager.FX_KEYPRESS_STANDARD
        }
        val volume = s.soundVolume()
        if (KeySamplesInUse.current?.play(effect, volume) == true) return
        try {
            if (volume == 0) {
                audioManager.playSoundEffect(fx, -1f)
            } else {
                audioManager.playSoundEffect(fx, volume / 100f)
            }
        } catch (ignored: Exception) {
        }
    }
}
