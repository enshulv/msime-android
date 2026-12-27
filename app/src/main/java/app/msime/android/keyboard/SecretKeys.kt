/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.provider.Settings

private val PRIVATE_OUTPUTS = setOf(
    AudioDeviceInfo.TYPE_WIRED_HEADSET,
    AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
    AudioDeviceInfo.TYPE_USB_HEADSET
)

fun withheldFromSpeech(context: Context, secretField: Boolean): Boolean = secretField && !mayReadPasswordKeys(context)

@Suppress("DEPRECATION")
private fun mayReadPasswordKeys(context: Context): Boolean =
    Settings.Secure.getInt(context.contentResolver, Settings.Secure.ACCESSIBILITY_SPEAK_PASSWORD, 0) != 0 ||
        context.getSystemService(AudioManager::class.java)
            ?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .orEmpty()
            .any { it.type in PRIVATE_OUTPUTS }
