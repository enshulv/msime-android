/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.services.update

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import app.msime.android.R
import app.msime.android.net.FakeServer
import app.msime.android.settings.SettingsStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UpdateActivityTest {
    private val application get() = RuntimeEnvironment.getApplication()

    private fun descendants(view: View): Sequence<View> = sequence {
        yield(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) yieldAll(descendants(view.getChildAt(i)))
    }

    private fun settle(done: () -> Boolean) {
        var waited = 0
        while (!done() && waited++ < 100) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
    }

    @Test
    fun nothingIsRequestedUntilTheButtonIsPressed() {
        shadowOf(application.packageManager).getInternalMutablePackageInfo(application.packageName).versionName =
            "0.1.0"
        FakeServer { it.respond(403, "no") }.use { proxy ->
            val settings = SettingsStore(application)
            settings.setProxyMode("custom")
            settings.setProxyServer("127.0.0.1:${proxy.port}")

            val screen = Robolectric.buildActivity(UpdateActivity::class.java).setup().get()
            settle { proxy.connections.get() > 0 }
            assertEquals(0, proxy.connections.get())

            val label = screen.getString(R.string.check_update)
            descendants(screen.findViewById(android.R.id.content))
                .filterIsInstance<Button>()
                .first { it.text.toString() == label }
                .performClick()
            settle { proxy.connections.get() > 0 }
            assertTrue(proxy.connections.get() > 0)
        }
    }
}
