/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

open class DebugApplication : MsimeApplication() {
    open fun processName(): String = getProcessName()

    override fun onCreate() {
        if (!processName().endsWith(PAGE_PROCESS)) super.onCreate()
    }

    companion object {
        const val PAGE_PROCESS = ":page"
    }
}
