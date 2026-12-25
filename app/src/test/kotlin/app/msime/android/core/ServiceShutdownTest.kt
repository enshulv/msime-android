/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.core

import app.msime.android.settings.SettingsStore
import app.msime.android.testing.FakeContext
import org.junit.Test

class ServiceShutdownTest {
    @Test
    fun quickPhrasesLoadingAfterTheEngineIsClosedDoesNotThrow() {
        val context = FakeContext()
        context.preferences("msime_settings").edit().putString(SettingsStore.K_QUICK_PHRASES, "dz\t地址").apply()
        val service = MsimeInputService()
        MsimeInputService::class.java.getDeclaredField("settings")
            .apply { isAccessible = true }
            .set(service, SettingsStore(context))
        val reload = MsimeInputService::class.java.getDeclaredMethod("reloadQuickPhrases")
        reload.isAccessible = true
        reload.invoke(service)
    }
}
