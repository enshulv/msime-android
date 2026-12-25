package app.msime.android.net

import android.util.Log

fun interface NetLog {
    fun record(line: String)
}

internal val androidNetLog = NetLog { Log.i("msime-net", it) }

internal fun logLine(request: NetRequest, status: Int?, failure: FailureKind?, millis: Long): String =
    "${request.feature.name.lowercase()} ${request.provider} ${request.endpoint.host} " +
        "status=${status ?: "-"} ${failure?.name?.lowercase() ?: "ok"} ${millis}ms"
