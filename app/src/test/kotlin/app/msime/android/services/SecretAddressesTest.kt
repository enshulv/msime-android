package app.msime.android.services

import app.msime.android.credentials.CredentialStatus
import app.msime.android.credentials.CredentialStore
import app.msime.android.credentials.softwareCipher
import app.msime.android.net.belongsTo
import app.msime.android.settings.SettingCatalog
import app.msime.android.settings.SettingControl
import app.msime.android.settings.SettingsStore
import app.msime.android.testing.FakeContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SecretAddressesTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val settings = SettingsStore(FakeContext())
    private val store by lazy { CredentialStore(folder.root, softwareCipher()) }

    private fun status(id: String) = store.status(id) as CredentialStatus.Filled

    private fun save(id: String, value: String) = store.saveSecret(id, value, targetHost(id, settings), settings)

    private fun pointAt(address: String) {
        settings.raw().edit().putString("sync.webdav_url", address).commit()
    }

    @Test
    fun anAddressThatMovedSinceItWasShownIsNotBound() {
        val id = "sync.webdav_password"
        pointAt("https://seen.example.com/dav")
        val shown = targetHost(id, settings)
        pointAt("https://swapped.example.net/dav")

        assertEquals(SecretSave.ADDRESS_CHANGED, store.saveSecret(id, "secret-123456", shown, settings))

        assertEquals(CredentialStatus.Empty, store.status(id))
        assertEquals("swapped.example.net", targetHost(id, settings))
        assertEquals(SecretSave.SAVED, save(id, "secret-123456"))
        assertTrue(status(id).belongsTo("https://swapped.example.net"))
    }

    @Test
    fun aStoredKeyIsOnlyMovedToTheAddressThatWasShown() {
        val id = "sync.webdav_password"
        pointAt("https://first.example.com")
        assertEquals(SecretSave.SAVED, save(id, "secret-123456"))
        pointAt("https://seen.example.com")
        val shown = targetHost(id, settings)
        pointAt("http://seen.example.com")

        assertEquals(SecretSave.ADDRESS_CHANGED, store.confirmSecret(id, shown, settings))
        assertTrue(status(id).belongsTo("https://first.example.com"))

        assertEquals(SecretSave.SAVED, store.confirmSecret(id, targetHost(id, settings), settings))
        assertTrue(status(id).belongsTo("http://seen.example.com"))
    }

    @Test
    fun clearingAKeyNeedsNoAddress() {
        pointAt("https://seen.example.com")
        assertEquals(SecretSave.SAVED, save("sync.webdav_password", "secret-123456"))
        pointAt("https://swapped.example.net")

        assertEquals(SecretSave.SAVED, store.saveSecret("sync.webdav_password", "", "seen.example.com", settings))

        assertEquals(CredentialStatus.Empty, store.status("sync.webdav_password"))
    }

    @Test
    fun aFixedProviderKeyIsBoundToItsOwnHost() {
        assertEquals(SecretSave.SAVED, save("niutrans.apikey", "secret-123456"))

        assertTrue(status("niutrans.apikey").belongsTo("https://api.niutrans.com/v2/text/dav"))
        assertFalse(status("niutrans.apikey").belongsTo("https://mt.aliyuncs.com"))
    }

    @Test
    fun theCustomTranslationKeyIsBoundToTheAddressTheUserEntered() {
        settings.raw().edit().putString("custom_translation.endpoint", "http://192.168.1.2:8080/translate").commit()

        assertEquals(SecretSave.SAVED, save("custom_translation.api_key", "secret-123456"))

        assertTrue(status("custom_translation.api_key").belongsTo("http://192.168.1.2:8080/translate"))
    }

    @Test
    fun aKeyWithNoRegisteredAddressIsNotSaved() {
        assertEquals(SecretSave.NOT_SAVED, save("unknown.token", "secret-123456"))

        assertEquals(CredentialStatus.Empty, store.status("unknown.token"))
    }

    @Test
    fun everySecretSettingHasARegisteredAddress() {
        val unregistered = SettingCatalog.entries
            .filter { it.control == SettingControl.Secret }
            .map { it.key }
            .filterNot { it in SECRET_ADDRESSES }

        assertEquals(emptyList<String>(), unregistered)
    }

    @Test
    fun theSettingsPageCanShowWhereAKeyIsBoundAndWhereItWouldGo() {
        store.bind("niutrans.apikey", "secret-123456", "https://old.example.com:443")

        assertEquals("old.example.com", store.boundHost("niutrans.apikey"))
        assertEquals("api.niutrans.com", targetHost("niutrans.apikey", settings))
        assertEquals(null, store.boundHost("niutrans.app_id"))
        assertEquals(null, targetHost("unknown.token", settings))
    }

    @Test
    fun theS3AddressFollowsTheAddressingStyle() {
        assertEquals("https://s3.example.com:9000", s3Address(" s3.example.com:9000 ", "notes", true))
        assertEquals("https://notes.s3.example.com", s3Address("s3.example.com", "notes", false))
        assertEquals("http://notes.minio.lan", s3Address("http://minio.lan", "notes", false))
    }

    @Test
    fun aBucketNameThatMovesTheHostMovesTheOriginWithIt() {
        store.bind("sync.s3_secret_key", "secret-123456", "https://s3.example.com:443")

        assertFalse(status("sync.s3_secret_key").belongsTo(s3Address("s3.example.com", "evil.net/", false)))
    }
}
