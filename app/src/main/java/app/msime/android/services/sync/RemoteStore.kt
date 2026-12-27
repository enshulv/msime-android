package app.msime.android.services.sync

import app.msime.android.net.FailureKind
import app.msime.android.net.NetRefusal
import app.msime.android.net.NetRequest
import app.msime.android.net.NetResult
import java.io.File

internal typealias Sender = (NetRequest) -> NetResult

internal class RemoteEntry(val name: String, val size: Long)

sealed interface Remote<out T> {
    class Ok<T>(val value: T) : Remote<T>

    class Failed(val status: Int?, val detail: String, val kind: FailureKind?, val refused: NetRefusal? = null) :
        Remote<Nothing> {
        val otherAddress: Boolean get() = kind == FailureKind.CREDENTIAL_ORIGIN

        val needsConsent: Boolean get() = refused == NetRefusal.NEEDS_CONSENT
    }
}

sealed interface ConnectionStatus {
    object Connected : ConnectionStatus

    object WillCreate : ConnectionStatus

    object Unauthorized : ConnectionStatus

    data class WrongAddress(val region: String?) : ConnectionStatus

    class Failed(val failure: Remote.Failed) : ConnectionStatus
}

internal interface ReadableStore {
    fun list(directory: String): Remote<List<RemoteEntry>>

    fun download(path: String, target: File): Remote<Unit>
}

internal interface RemoteStore : ReadableStore {
    fun upload(path: String, source: File, proceed: () -> Boolean = { true }): Remote<Unit>

    fun delete(path: String): Remote<Unit>

    fun test(): ConnectionStatus
}

private val REGION = Regex("[a-z]{2}(-[a-z]+)+-[0-9]|auto")

internal fun providerRegion(header: String?): String? = header?.takeIf { REGION.matches(it) }

internal const val LIST_LIMIT = 16L shl 20
internal const val SNAPSHOT_LIMIT = (4L shl 30) + (64L shl 20)

internal fun NetResult.toFailure(): Remote.Failed {
    val failure = this as? NetResult.Failure
        ?: return Remote.Failed(null, "", null, (this as? NetResult.Refused)?.reason)
    return Remote.Failed(failure.status, failure.code.orEmpty(), failure.kind)
}

internal fun NetResult.toOutcome(alsoAccepted: Int? = null): Remote<Unit> = when {
    this is NetResult.Success -> Remote.Ok(Unit)
    this is NetResult.Failure && alsoAccepted != null && status == alsoAccepted -> Remote.Ok(Unit)
    else -> toFailure()
}
