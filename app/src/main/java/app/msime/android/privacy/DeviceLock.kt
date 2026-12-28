/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.privacy

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter

class DeviceLock(private val context: Context) {
    private val keyguard = context.getSystemService(KeyguardManager::class.java)

    val locked: Boolean
        get() = keyguard?.isDeviceLocked == true

    fun whenLocking(action: () -> Unit): () -> Unit {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (keyguard?.isDeviceSecure == true) action()
            }
        }
        context.registerReceiver(receiver, IntentFilter(Intent.ACTION_SCREEN_OFF))
        return { context.unregisterReceiver(receiver) }
    }
}
