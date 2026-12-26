package app.msime.android.net

import android.content.Context
import app.msime.android.data.diagnostics.diagnosticLog

object DiagnosticNetLog {
    fun of(context: Context): NetLog = NetLog(diagnosticLog(context) { false }::network)
}
