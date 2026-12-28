package app.msime.android.services.sync

import app.msime.android.credentials.CredentialEditor
import app.msime.android.credentials.CredentialStatus
import app.msime.android.data.backup.BackupContent
import app.msime.android.data.backup.BackupRepository
import app.msime.android.data.backup.DictionaryImport
import app.msime.android.data.backup.ModelCounts
import app.msime.android.data.backup.Restore
import app.msime.android.data.backup.RestoreMode
import app.msime.android.data.backup.Written
import app.msime.android.net.Cancellation
import app.msime.android.net.NetRequest
import app.msime.android.net.NetResult
import app.msime.android.services.ModelBackup
import app.msime.android.services.SecretBindings
import app.msime.android.services.SecretSave
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.read
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicReference

sealed interface SyncOutcome<out T> {
    data class Done<T>(val value: T) : SyncOutcome<T>

    object Disabled : SyncOutcome<Nothing>

    object Busy : SyncOutcome<Nothing>

    data class Missing(val keys: List<String>) : SyncOutcome<Nothing>

    class Failed(val failure: Remote.Failed) : SyncOutcome<Nothing>

    object LocalFailure : SyncOutcome<Nothing>

    object BadAddress : SyncOutcome<Nothing>

    class ListStale(val failure: Remote.Failed) : SyncOutcome<Nothing>
}

enum class SecretState { EMPTY, UNREADABLE, FILLED, OTHER_ADDRESS }

class SyncService internal constructor(
    private val settings: SettingsStore,
    private val credentials: CredentialEditor,
    private val backup: BackupRepository,
    private val identity: DeviceIdentity,
    private val journal: SyncJournal,
    private val scratch: File,
    private val deviceName: String,
    private val connect: (Cancellation) -> (NetRequest) -> NetResult,
    private val clock: () -> Long,
    private val random: () -> Long,
    private val models: ModelBackup? = null,
    private val metered: () -> Boolean = { false }
) {
    private val running = AtomicReference<Cancellation?>(null)
    private val bindings = SecretBindings(credentials, settings)

    fun upload(automatic: Boolean = false): SyncOutcome<Written> {
        val outcome = operate(android = true) { store ->
            val sent = uploadSnapshot(store)
            if (sent !is SyncOutcome.Done || !includeModels()) return@operate sent
            val failed = modelSync(store)?.upload(identity.id()) { !automatic || !metered() } ?: 0
            SyncOutcome.Done(sent.value.copy(modelsFailed = failed))
        }
        if (automatic) remember(outcome)
        if (outcome is SyncOutcome.Done) {
            journal.clear()
            if (automatic && outcome.value.modelsFailed > 0) {
                journal.record(SyncFailure(clock(), modelFailure(outcome.value.modelsFailed)))
            }
        }
        return outcome
    }

    private fun uploadSnapshot(store: RemoteStore): SyncOutcome<Written> = scratch.withTemporaryFile { archive ->
        val written = backup.write(archive, includeSkins())
            ?: return@withTemporaryFile SyncOutcome.LocalFailure
        when (val result = directory(store).upload(archive, deviceName, snapshotsToKeep())) {
            UploadResult.Done -> SyncOutcome.Done(written)
            is UploadResult.ListStale -> SyncOutcome.ListStale(result.failure)
            is UploadResult.Failed -> SyncOutcome.Failed(result.failure)
        }
    }

    private fun modelSync(store: RemoteStore) =
        models?.let { ModelSync(store, it, scratch, { running.get()?.cancelled == true }) }

    fun devices(): SyncOutcome<List<SyncDevice>> = operate(android = true) { directory(it).list().asOutcome() }

    fun restore(device: SyncDevice): SyncOutcome<Restore> = operate(android = true) { store ->
        val outcome = downloaded(directory(store)::fetch, device) { backup.restore(it, RestoreMode.SYNC) }
        val done = (outcome as? SyncOutcome.Done)?.value as? Restore.Done ?: return@operate outcome
        val sync = modelSync(store) ?: return@operate outcome
        var waiting = 0L
        val carried = sync.restore(device.id) { bytes ->
            if (metered()) waiting = bytes
            waiting == 0L
        }
        SyncOutcome.Done(done.copy(models = done.models + carried, modelsWaiting = waiting))
    }

    fun restoreModels(device: SyncDevice): SyncOutcome<ModelCounts> = operate(android = true) { store ->
        SyncOutcome.Done(modelSync(store)?.restore(device.id) ?: ModelCounts())
    }

    fun windowsDevices(): SyncOutcome<List<SyncDevice>> = operate(android = false) { catalog(it).list().asOutcome() }

    fun importWindows(device: SyncDevice): SyncOutcome<DictionaryImport> = operate(android = false) { store ->
        downloaded(catalog(store)::fetch, device) { backup.importDictionaries(it) }
    }

    fun test(): SyncOutcome<ConnectionStatus> =
        operate(android = true, requiresEnabled = false) { SyncOutcome.Done(it.test()) }

    fun cancel() {
        running.get()?.cancel()
    }

    fun lastFailure(): SyncFailure? = journal.last()

    fun contents(): List<BackupContent> = backup.contents(includeSkins(), includePacks = false) +
        listOfNotNull(BackupContent.MODELS.takeIf { includeModels() })

    fun modelBytes(): Long = models?.installedBytes() ?: 0

    private fun includeModels() = settings.read(SettingKeys.SyncIncludeModels)

    private fun includeSkins() = settings.read(SettingKeys.SyncIncludeSkins)

    fun secretTarget(key: String): String? = bindings.target(key)

    fun saveSecret(key: String, value: String, shownHost: String?): SecretSave = bindings.save(key, value, shownHost)

    fun secretState(key: String): SecretState = when (val status = credentials.status(key)) {
        CredentialStatus.Empty -> SecretState.EMPTY

        CredentialStatus.Unreadable -> SecretState.UNREADABLE

        is CredentialStatus.Filled ->
            if (bindings.matches(key, status)) {
                SecretState.FILLED
            } else {
                SecretState.OTHER_ADDRESS
            }
    }

    private fun <T> operate(
        android: Boolean,
        requiresEnabled: Boolean = true,
        action: (RemoteStore) -> SyncOutcome<T>
    ): SyncOutcome<T> {
        val cancellation = Cancellation()
        if (!running.compareAndSet(null, cancellation)) return SyncOutcome.Busy
        return try {
            if (requiresEnabled && !enabled()) return SyncOutcome.Disabled
            when (val configured = configure(settings, credentials, clock)) {
                Configured.Off -> SyncOutcome.Disabled

                is Configured.Missing -> SyncOutcome.Missing(configured.keys)

                is Configured.Ready ->
                    configured.open(android, connect(cancellation))?.let(action)
                        ?: SyncOutcome.BadAddress
            }
        } catch (e: IOException) {
            SyncOutcome.LocalFailure
        } finally {
            running.set(null)
        }
    }

    private fun <T> downloaded(
        fetch: (SyncDevice, File) -> Remote<Unit>,
        device: SyncDevice,
        use: (File) -> T
    ): SyncOutcome<T> = scratch.withTemporaryFile { archive ->
        when (val result = fetch(device, archive)) {
            is Remote.Ok -> SyncOutcome.Done(use(archive))
            is Remote.Failed -> SyncOutcome.Failed(result)
        }
    }

    private fun <T> Remote<T>.asOutcome(): SyncOutcome<T> = when (this) {
        is Remote.Ok -> SyncOutcome.Done(value)
        is Remote.Failed -> SyncOutcome.Failed(this)
    }

    private fun directory(store: RemoteStore) = DeviceDirectory(store, identity.id(), scratch, clock, random)

    private fun catalog(store: ReadableStore) = DeviceCatalog(store, identity.id(), scratch)

    private fun enabled() = settings.read(SettingKeys.SyncEnabled)

    private fun snapshotsToKeep() = settings
        .read(SettingKeys.SyncKeepSnapshots)
        .coerceIn(SettingKeys.SyncKeepSnapshots.MIN, SettingKeys.SyncKeepSnapshots.MAX)

    private fun remember(outcome: SyncOutcome<*>) {
        val reason = when (outcome) {
            is SyncOutcome.Done, SyncOutcome.Disabled, SyncOutcome.Busy -> return
            is SyncOutcome.Failed -> describe(outcome.failure)
            is SyncOutcome.ListStale -> describe(outcome.failure)
            is SyncOutcome.Missing -> outcome.keys.joinToString(",")
            SyncOutcome.LocalFailure -> "local"
            SyncOutcome.BadAddress -> "address"
        }
        journal.record(SyncFailure(clock(), reason))
    }

    private fun describe(failure: Remote.Failed): String = listOfNotNull(
        failure.status?.toString(),
        failure.kind?.name,
        failure.refused?.name,
        failure.detail.ifEmpty { null }
    )
        .joinToString(" ")
}
