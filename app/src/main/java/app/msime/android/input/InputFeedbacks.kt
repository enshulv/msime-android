/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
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
import app.msime.android.settings.SettingsStore

object InputFeedbacks {
    enum class SoundEffect {
        STANDARD,
        SPACE_BAR,
        DELETE,
        RETURN
    }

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

    @Suppress("DEPRECATION")
    fun haptic(view: View?, longPress: Boolean, keyUp: Boolean) {
        val s = settings
        if (s == null || view == null) return
        val mode = s.hapticMode()
        if (mode == SettingsStore.FEEDBACK_DISABLED) return
        if (mode == SettingsStore.FEEDBACK_FOLLOW_SYSTEM && !systemHapticFeedback) return

        val context = view.context
        val duration = (if (longPress) s.vibrateLongMs() else s.vibrateMs()).toLong()
        val amplitude = s.vibrateAmplitude()
        val hfc = if (longPress) {
            HapticFeedbackConstants.LONG_PRESS
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1 && keyUp) {
            HapticFeedbackConstants.KEYBOARD_RELEASE
        } else {
            HapticFeedbackConstants.KEYBOARD_TAP
        }

        if (duration > 0) {
            val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator?
            if (vibrator == null || !vibrator.hasVibrator()) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && amplitude != 0) {
                vibrator.vibrate(VibrationEffect.createOneShot(duration, amplitude))
            } else {
                vibrator.vibrate(VibrationEffect.createOneShot(duration, VibrationEffect.DEFAULT_AMPLITUDE))
            }
        } else {
            var flags = HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING
            if (mode == SettingsStore.FEEDBACK_ENABLED) {
                flags = flags or HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING
            }
            view.performHapticFeedback(hfc, flags)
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
