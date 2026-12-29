/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.community

import java.util.concurrent.ExecutionException
import java.util.concurrent.Executor
import java.util.concurrent.FutureTask

internal fun <T> Executor.onEngine(action: () -> T): T {
    val task = FutureTask(action)
    execute(task)
    return try {
        task.get()
    } catch (e: ExecutionException) {
        throw e.cause ?: e
    }
}
