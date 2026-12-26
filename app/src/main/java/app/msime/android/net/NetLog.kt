package app.msime.android.net

fun interface NetLog {
    fun record(line: String)
}

internal fun logLine(request: NetRequest, status: Int?, failure: FailureKind?, millis: Long): String =
    "${request.feature.name.lowercase()} ${request.provider} ${request.endpoint.host} " +
        "status=${status ?: "-"} ${failure?.name?.lowercase() ?: "ok"} ${millis}ms"
