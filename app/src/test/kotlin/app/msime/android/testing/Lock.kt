/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.testing

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Looper
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

private fun keyguard() = shadowOf(
    RuntimeEnvironment.getApplication().getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
)

fun lockDevice() {
    keyguard().setIsDeviceSecure(true)
    keyguard().setIsDeviceLocked(true)
}

fun unlockDevice() = keyguard().setIsDeviceLocked(false)

fun screenOff(secure: Boolean) {
    keyguard().setIsDeviceSecure(secure)
    RuntimeEnvironment.getApplication().sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))
    shadowOf(Looper.getMainLooper()).idle()
}
