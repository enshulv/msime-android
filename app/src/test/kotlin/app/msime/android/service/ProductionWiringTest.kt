package app.msime.android.service

import android.os.Looper
import app.msime.android.data.backup.Restore
import app.msime.android.data.backup.RestoreMode
import app.msime.android.data.backup.SecretsPort
import app.msime.android.net.FakeServer
import app.msime.android.net.NetFeature
import app.msime.android.services.Backups
import app.msime.android.services.NetworkNotices
import app.msime.android.services.sync.SyncServices
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import java.io.File
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ProductionWiringTest {
    private val server = FakeServer { it.respond(404) }
    private val settings get() = SettingsStore(application)
    private val notices get() = NetworkNotices(application)

    @After
    fun close() = server.close()

    private fun agree(feature: NetFeature) = assertTrue(notices.accept(notices.offer(feature)))

    private fun syncTo(address: String) {
        settings.setString(SettingKeys.SyncBackend.STORAGE, "webdav")
        settings.setString("sync.webdav_url", address)
        settings.setBool(SettingKeys.SyncEnabled.STORAGE, true)
    }

    @Test
    fun theSyncServiceSendsNotAByteUntilTheAddressIsAgreedTo() {
        syncTo(server.url)
        SyncServices.shared(application).devices()
        assertEquals(0, server.connections.get())
        agree(NetFeature.SYNC)
        SyncServices.shared(application).devices()
        assertTrue(server.connections.get() > 0)
    }

    @Test
    fun aRestoreThroughTheAppAssemblyDoesNotReviveAnOldAgreement() {
        syncTo(server.url)
        agree(NetFeature.SYNC)
        val backups = Backups.create(application, SecretsPort { emptyList() })
        val file = File(application.cacheDir, "wiring.zip")
        assertNotNull(backups.write(file, false))
        syncTo("https://unconfirmed.invalid/")
        assertTrue(backups.restore(file, RestoreMode.FILE) is Restore.Done)
        assertEquals(server.url, settings.getString("sync.webdav_url", null))
        SyncServices.shared(application).devices()
        assertEquals(0, server.connections.get())
    }

    private fun typeWithTranslation() {
        ServiceHarness().type("nihao")
        repeat(20) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200))
            Thread.sleep(50)
        }
    }

    @Test
    fun theKeyboardSendsNotAByteUntilTheTranslatorIsAgreedTo() {
        settings.setBool(SettingKeys.GeneralCandidateTranslations.STORAGE, true)
        settings.setString(SettingKeys.TranslationProvider.STORAGE, "custom")
        settings.setString(SettingKeys.CustomTranslationEndpoint.STORAGE, "${server.url}/translate")
        typeWithTranslation()
        assertEquals(0, server.connections.get())
        agree(NetFeature.TRANSLATION)
        typeWithTranslation()
        assertTrue(server.connections.get() > 0)
    }
}
