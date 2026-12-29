/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.data

import java.util.concurrent.Executor
import java.util.concurrent.Executors

val statisticsExecutor: Executor by lazy {
    Executors.newSingleThreadExecutor { task -> Thread(task, "msime-statistics").apply { isDaemon = true } }
}

val dataExecutor: Executor by lazy {
    Executors.newSingleThreadExecutor { task -> Thread(task, "msime-data").apply { isDaemon = true } }
}
