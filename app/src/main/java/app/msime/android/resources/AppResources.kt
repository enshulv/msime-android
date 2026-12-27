/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.resources

import android.content.Context
import android.net.ConnectivityManager
import app.msime.android.net.DiagnosticNetLog
import app.msime.android.net.NetClient
import app.msime.android.net.NetworkGate
import app.msime.android.settings.SettingsStore
import java.io.File
import java.util.concurrent.Executors

private var shared: OptionalResources? = null

@Synchronized
fun optionalResources(context: Context): OptionalResources =
    shared ?: create(context.applicationContext).also { shared = it }

private fun create(context: Context): OptionalResources {
    val client =
        NetClient(
            SettingsStore(context),
            NetworkGate.BUTTONS_ONLY,
            context.mainExecutor,
            DiagnosticNetLog.of(context),
            credentials = null
        )
    val connectivity = context.getSystemService(ConnectivityManager::class.java)
    return OptionalResources(
        root = File(context.noBackupFilesDir, "resources"),
        catalog = resourceCatalog + providedResources(),
        fetcher = netResourceFetcher(client),
        metered = { connectivity.isActiveNetworkMetered },
        deliver = context.mainExecutor,
        worker = Executors.newCachedThreadPool { Thread(it, "msime-resources").apply { isDaemon = true } }
    )
}
