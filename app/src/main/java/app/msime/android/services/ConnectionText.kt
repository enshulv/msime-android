package app.msime.android.services

import android.content.Context
import app.msime.android.R
import app.msime.android.net.FailureKind
import app.msime.android.net.FailureReason

fun ConnectionOutcome.Failed.describe(context: Context): String = describe { context.getString(it) }

fun ConnectionOutcome.Failed.describe(words: (Int) -> String): String = listOfNotNull(
    words(reason.text),
    status?.takeIf { it !in 200..299 }?.let { "HTTP $it" },
    detail.ifEmpty { null }
).joinToString(" · ")

fun describeRejection(words: (Int) -> String, reason: FailureReason, status: Int?, code: String): String =
    ConnectionOutcome.Failed(FailureKind.REJECTED, status, code, reason).describe(words)

private val FailureReason.text: Int
    get() = when (this) {
        FailureReason.KEY -> R.string.connection_failed_key
        FailureReason.ADDRESS -> R.string.connection_failed_address
        FailureReason.QUOTA -> R.string.connection_failed_quota
        FailureReason.TIMEOUT -> R.string.connection_failed_timeout
        FailureReason.UNREACHABLE -> R.string.connection_failed_unreachable
        FailureReason.KEY_MOVED -> R.string.secret_other_address
        FailureReason.KEY_MISSING -> R.string.connection_failed_key_missing
        FailureReason.RESPONSE -> R.string.connection_failed_response
        FailureReason.SERVER -> R.string.connection_failed_server
    }
