/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2023 Fcitx5 for Android Contributors
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 *
 * Ported from fcitx5-android data/InputFeedbacks.kt (Java rewrite).
 */
package app.msime.android.input;

import android.content.Context;
import android.media.AudioManager;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.Settings;
import android.view.HapticFeedbackConstants;
import android.view.View;

import app.msime.android.settings.SettingsStore;

/**
 * Key press sound &amp; haptic feedback shared by the custom-drawn keyboard,
 * candidate strip and pickers. Modes (following system / enabled / disabled),
 * durations, amplitudes and sound volume mirror fcitx5-android.
 */
public final class InputFeedbacks {

    public enum SoundEffect {
        STANDARD, SPACE_BAR, DELETE, RETURN
    }

    private static volatile SettingsStore settings;
    private static volatile boolean systemSoundEffects = false;
    private static volatile boolean systemHapticFeedback = false;

    private InputFeedbacks() {}

    public static void init(Context context) {
        settings = new SettingsStore(context);
        syncSystemPrefs(context);
    }

    public static void syncSystemPrefs(Context context) {
        try {
            systemSoundEffects = Settings.System.getInt(context.getContentResolver(),
                    Settings.System.SOUND_EFFECTS_ENABLED, 1) == 1;
        } catch (Exception ignored) {
            systemSoundEffects = true;
        }
        try {
            // Replaced by VibrationAttributes.USAGE_TOUCH on newer Android, but
            // this setting still reflects the user's touch feedback preference.
            systemHapticFeedback = Settings.System.getInt(context.getContentResolver(),
                    Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) == 1;
        } catch (Exception ignored) {
            systemHapticFeedback = true;
        }
    }

    private static SettingsStore settings() {
        return settings;
    }

    public static void haptic(View view, boolean longPress, boolean keyUp) {
        SettingsStore s = settings();
        if (s == null || view == null) return;
        int mode = s.hapticMode();
        if (mode == SettingsStore.FEEDBACK_DISABLED) return;
        if (mode == SettingsStore.FEEDBACK_FOLLOW_SYSTEM && !systemHapticFeedback) return;

        Context context = view.getContext();
        long duration = longPress ? s.vibrateLongMs() : s.vibrateMs();
        int amplitude = s.vibrateAmplitude();
        int hfc;
        if (longPress) {
            hfc = HapticFeedbackConstants.LONG_PRESS;
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1 && keyUp) {
            hfc = HapticFeedbackConstants.KEYBOARD_RELEASE;
        } else {
            hfc = HapticFeedbackConstants.KEYBOARD_TAP;
        }

        if (duration > 0) {
            Vibrator vibrator = (Vibrator) context.getSystemService(Context.VIBRATOR_SERVICE);
            if (vibrator == null || !vibrator.hasVibrator()) return;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && amplitude != 0) {
                vibrator.vibrate(VibrationEffect.createOneShot(duration, amplitude));
            } else {
                vibrator.vibrate(VibrationEffect.createOneShot(duration,
                        VibrationEffect.DEFAULT_AMPLITUDE));
            }
        } else {
            int flags = HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING;
            if (mode == SettingsStore.FEEDBACK_ENABLED) {
                // FLAG_IGNORE_GLOBAL_SETTING is deprecated but still honored.
                flags |= HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING;
            }
            view.performHapticFeedback(hfc, flags);
        }
    }

    public static void sound(Context context, SoundEffect effect) {
        SettingsStore s = settings();
        if (s == null || context == null) return;
        int mode = s.soundMode();
        if (mode == SettingsStore.FEEDBACK_DISABLED) return;
        if (mode == SettingsStore.FEEDBACK_FOLLOW_SYSTEM && !systemSoundEffects) return;
        AudioManager audioManager = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        if (audioManager == null) return;
        int fx;
        switch (effect) {
            case SPACE_BAR:
                fx = AudioManager.FX_KEYPRESS_SPACEBAR;
                break;
            case DELETE:
                fx = AudioManager.FX_KEYPRESS_DELETE;
                break;
            case RETURN:
                fx = AudioManager.FX_KEYPRESS_RETURN;
                break;
            case STANDARD:
            default:
                fx = AudioManager.FX_KEYPRESS_STANDARD;
                break;
        }
        int volume = s.soundVolume();
        try {
            if (volume == 0) {
                audioManager.playSoundEffect(fx, -1f);
            } else {
                audioManager.playSoundEffect(fx, volume / 100f);
            }
        } catch (Exception ignored) {
        }
    }
}
