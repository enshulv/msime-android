/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

class PageProcessApplication : DebugApplication() {
    override fun processName() = "app.msime.android.dev" + DebugApplication.PAGE_PROCESS
}

@RunWith(RobolectricTestRunner::class)
class DebugApplicationTest {
    private fun staleUpgradeFileAfterStart(): File {
        val application = RuntimeEnvironment.getApplication() as DebugApplication
        val stale = File(application.cacheDir, "upgrade/stale")
        stale.parentFile?.mkdirs()
        stale.writeText("stale")
        application.onCreate()
        return stale
    }

    @Test
    @Config(application = PageProcessApplication::class)
    fun thePageProcessLeavesUserDataAlone() {
        assertTrue(staleUpgradeFileAfterStart().exists())
    }

    @Test
    @Config(application = DebugApplication::class)
    fun theKeyboardProcessStartsAsBefore() {
        assertFalse(staleUpgradeFileAfterStart().exists())
    }
}
