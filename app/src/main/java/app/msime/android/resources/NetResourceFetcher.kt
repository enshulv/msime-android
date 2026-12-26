/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.resources

import app.msime.android.net.Endpoint
import app.msime.android.net.FailureKind
import app.msime.android.net.NetClient
import app.msime.android.net.NetFeature
import app.msime.android.net.NetRequest
import app.msime.android.net.NetResult
import app.msime.android.net.NetTimeouts
import java.net.URI

private const val MOST_REDIRECTS = 5
private val REDIRECTS = setOf(301, 302, 303, 307, 308)

fun netResourceFetcher(client: NetClient) = ResourceFetcher { url, target, cancellation, progress ->
    var address: String? = url
    var outcome = FetchResult.FAILED
    var redirects = 0
    while (address != null && redirects <= MOST_REDIRECTS) {
        val endpoint = Endpoint.builtIn(address) ?: break
        val result = client.execute(
            NetRequest(
                NetFeature.DOWNLOAD,
                "resource",
                endpoint,
                NetTimeouts.DOWNLOAD,
                retryDelaysMillis = NetRequest.SYNC_RETRY_DELAYS,
                saveTo = target,
                received = progress
            ),
            cancellation
        )
        var next: String? = null
        if (result is NetResult.Success) outcome = FetchResult.DONE
        if (result is NetResult.Failure && result.kind == FailureKind.TOO_LARGE) outcome = FetchResult.TOO_LARGE
        if (result is NetResult.Failure && result.status in REDIRECTS) {
            next = result.headers["location"]?.let { URI(endpoint.address).resolve(it).toString() }
            redirects++
        }
        address = next
    }
    if (cancellation.cancelled) FetchResult.CANCELLED else outcome
}
