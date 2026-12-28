package app.msime.android.services.sync

import android.content.Context
import android.net.ConnectivityManager
import android.os.Build
import app.msime.android.credentials.CredentialEditor
import app.msime.android.credentials.CredentialVault
import app.msime.android.data.backup.BackupScratch
import app.msime.android.net.DiagnosticNetLog
import app.msime.android.net.NetClient
import app.msime.android.resources.optionalResources
import app.msime.android.services.Backups
import app.msime.android.services.ModelBackup
import app.msime.android.services.NetworkNotices
import app.msime.android.services.SecretBindings
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.read
import java.io.File
import java.security.SecureRandom
import java.util.concurrent.Executor

private const val REVISION_BOUND = 1_000_000_000

object SyncServices {
    private var instance: Pair<Context, SyncService>? = null

    @Synchronized
    fun shared(context: Context): SyncService {
        val application = context.applicationContext
        instance?.let { (owner, service) -> if (owner === application) return service }
        return create(application).also { instance = application to it }
    }

    private fun create(context: Context): SyncService {
        val settings = SettingsStore(context)
        val gate = NetworkNotices.gate(context, settings) { false }
        val credentials = CredentialEditor.open(context)
        val vault = CredentialVault.open(context)
        val client =
            NetClient(
                settings,
                gate,
                deliver = Executor {
                    it.run()
                },
                log = DiagnosticNetLog.of(context),
                credentials = vault
            )
        val directory = File(context.filesDir, "sync")
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        val random = SecureRandom()
        return SyncService(
            settings = settings,
            credentials = credentials,
            backup = Backups.create(context, SecretBindings(credentials, settings)),
            identity = DeviceIdentity(File(directory, "device_id")),
            journal = SyncJournal(File(directory, "last_failure")),
            scratch = BackupScratch(context.cacheDir).syncDirectory,
            deviceName = Build.MODEL,
            connect = { cancellation -> { request -> client.execute(request, cancellation) } },
            clock = System::currentTimeMillis,
            random = { random.nextInt(REVISION_BOUND).toLong() },
            models = ModelBackup(optionalResources(context)),
            metered = { connectivity.isActiveNetworkMetered }
        )
    }
}
