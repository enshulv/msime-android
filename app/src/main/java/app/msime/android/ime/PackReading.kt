/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.os.Handler
import android.os.Looper
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

internal val packReader: ExecutorService by lazy {
    Executors.newSingleThreadExecutor { task -> Thread(task, "msime-packs").apply { isDaemon = true } }
}

internal fun <T> readPacks(read: () -> T, use: (T) -> Unit) {
    val main = Handler(Looper.getMainLooper())
    packReader.execute {
        val result = runCatching(read)
        main.post { result.onSuccess(use) }
    }
}
