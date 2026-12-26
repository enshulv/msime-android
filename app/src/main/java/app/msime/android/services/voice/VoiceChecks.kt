package app.msime.android.services.voice

import android.content.Context
import app.msime.android.credentials.CredentialEditor
import app.msime.android.credentials.CredentialVault
import app.msime.android.net.Cancellation
import app.msime.android.net.DiagnosticNetLog
import app.msime.android.net.NetClient
import app.msime.android.net.NetworkGate
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.VoiceSettings
import app.msime.android.settings.tokenKey
import java.util.concurrent.Executor

fun interface PendingCheck {
    fun cancel()
}

class VoiceChecks(
    private val settings: VoiceSettings,
    private val services: VoiceServices,
    private val client: NetClient,
    private val background: Executor,
    private val main: Executor,
    private val release: () -> Unit = {}
) {
    fun testConfiguration(done: (VoiceStatus?) -> Unit): PendingCheck {
        var over = false
        val recognition = services.testConfiguration { status ->
            main.execute {
                if (!over) {
                    over = true
                    done(status)
                }
            }
        }
        return PendingCheck {
            over = true
            recognition.cancel()
        }
    }

    fun listPolishModels(done: (ModelList) -> Unit): PendingCheck {
        val cancellation = Cancellation()
        val provider = settings.polishProvider
        val endpoint = settings.polishEndpoint
        background.execute {
            val models = listModels(endpoint, provider.tokenKey(), provider.id, client, cancellation)
            main.execute { if (!cancellation.cancelled) done(models) }
        }
        return PendingCheck(cancellation::cancel)
    }

    fun choosePolishModel(name: String) = settings.setPolishModel(name)

    fun close() {
        client.cancelAll()
        release()
    }

    companion object {
        fun open(context: Context): VoiceChecks {
            val store = SettingsStore(context)
            val settings = VoiceSettings(store)
            val main = mainLoopExecutor()
            val scheduler = mainLoopScheduler()
            val background = voiceWorkers()
            val local = localVoice(context, scheduler)
            val client = NetClient(
                store,
                NetworkGate.TESTS_ONLY,
                main,
                DiagnosticNetLog.of(context),
                credentials = CredentialVault.open(context)
            )
            val services =
                VoiceServices(settings, CredentialEditor.open(context), client, background, scheduler, local)
            return VoiceChecks(settings, services, client, background, main, local::close)
        }
    }
}
