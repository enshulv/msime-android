package app.msime.android.services.sync

import app.msime.android.net.NetRefusal
import java.io.File

data class SyncFailure(val atMillis: Long, val reason: String)

val SyncFailure.needsConsent: Boolean get() = reason == NetRefusal.NEEDS_CONSENT.name

private const val MODELS_FAILED = "models "

internal fun modelFailure(count: Int) = "$MODELS_FAILED$count"

val SyncFailure.modelsFailed: Int? get() = reason.removePrefix(MODELS_FAILED).takeIf { it != reason }?.toIntOrNull()

internal class SyncJournal(private val file: File) {
    @Synchronized
    fun record(failure: SyncFailure) {
        file.parentFile?.mkdirs()
        file.writeText("${failure.atMillis}\n${failure.reason}")
    }

    @Synchronized
    fun clear() {
        file.delete()
    }

    @Synchronized
    fun last(): SyncFailure? {
        if (!file.isFile) return null
        val lines = file.readText().split('\n', limit = 2)
        val at = lines.first().toLongOrNull() ?: return null
        return SyncFailure(at, lines.getOrElse(1) { "" })
    }
}
