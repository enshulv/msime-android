package app.msime.android.services.sync

import app.msime.android.credentials.CredentialStore
import app.msime.android.credentials.CredentialVault
import app.msime.android.credentials.SecretCipher
import app.msime.android.net.NetClient
import app.msime.android.net.NetRequest
import app.msime.android.net.NetResult
import app.msime.android.net.NetworkGate
import app.msime.android.settings.SettingsStore
import app.msime.android.testing.FakeContext
import java.io.File
import java.nio.file.Files
import java.security.KeyStore
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executor

object PlainCipher : SecretCipher {
    override fun seal(plain: ByteArray, context: ByteArray) = plain

    override fun open(sealed: ByteArray, context: ByteArray) = sealed
}

fun netClient(vault: CredentialStore) = NetClient(
    settings = SettingsStore(FakeContext()),
    gate = NetworkGate({ _, _ -> true }, { true }, { false }),
    deliver = Executor { it.run() },
    log = {},
    userCertificates = { KeyStore.getInstance(KeyStore.getDefaultType()).apply { load(null) } },
    credentials = CredentialVault(vault)
)

class Sent {
    val requests = CopyOnWriteArrayList<NetRequest>()
    val vault = CredentialStore(scratch(), PlainCipher)
    private val client = netClient(vault)

    fun send(request: NetRequest): NetResult {
        requests.add(request)
        return client.execute(request)
    }
}

fun scratch(): File = Files.createTempDirectory("sync").toFile().apply { deleteOnExit() }

fun File.write(name: String, text: String): File = resolve(name).apply {
    parentFile?.mkdirs()
    writeText(text)
}
