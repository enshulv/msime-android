package app.msime.android.credentials

import android.content.Context
import android.content.ContextWrapper
import java.io.File
import java.security.GeneralSecurityException
import java.security.InvalidKeyException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

private const val HOME = "https://api.example.com:443"

private fun CredentialStore.value(id: String): String? = (revealForTransport(id, HOME) as? Revealed.Value)?.value

class CredentialStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun newKey(): SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    private inner class SoftwareCipher(private val key: SecretKey = newKey()) : AesGcmCipher() {
        override fun sealingKey(): SecretKey = key
        override fun openingKey(): SecretKey = key
    }

    private val cipher = SoftwareCipher()
    private val directory by lazy { File(folder.root, "credentials") }
    private val store by lazy { CredentialStore(directory, cipher) }

    private fun files() = directory.listFiles().orEmpty().sortedBy { it.name }

    @Test
    fun resettingRemovesEveryStoredFileAndDiscardsTheKey() {
        var discarded = 0
        val counting = object : SecretCipher by cipher {
            override fun discardKey() {
                discarded++
            }
        }
        val resettable = CredentialStore(directory, counting)
        assertTrue(resettable.bind("a", "one-secret", HOME))
        assertTrue(resettable.bind("b", "two-secret", HOME))

        assertTrue(resettable.reset())

        assertEquals(1, discarded)
        assertEquals(emptyList<File>(), files())
        assertEquals(CredentialStatus.Empty, resettable.status("a"))
        assertTrue(resettable.bind("a", "typed-again", HOME))
        assertEquals("typed-again", resettable.value("a"))
    }

    @Test
    fun aKeyThatCannotBeDiscardedLeavesTheFilesAndReportsFailure() {
        val stuck = object : SecretCipher by cipher {
            override fun discardKey() = throw java.security.GeneralSecurityException("stuck")
        }
        val resettable = CredentialStore(directory, stuck)
        assertTrue(resettable.bind("a", "one-secret", HOME))

        assertFalse(resettable.reset())

        assertEquals(1, files().size)
    }

    @Test
    fun savedValuesAreTrimmedAndReadBackPerProvider() {
        assertTrue(store.bind("ai.deepseek.api_key", "  sk-deep-1234 \n", HOME))
        assertTrue(store.bind("ai.openai.api_key", "sk-open-5678", HOME))
        assertEquals("sk-deep-1234", store.value("ai.deepseek.api_key"))
        assertEquals("sk-open-5678", store.value("ai.openai.api_key"))
        assertEquals("sk-deep-1234", CredentialStore(directory, cipher).value("ai.deepseek.api_key"))
    }

    @Test
    fun onlyCiphertextReachesTheDiskAndEveryWriteUsesAFreshVector() {
        store.bind("a", "PLAINMARK", HOME)
        val first = files().single().readBytes()
        assertFalse(String(first, Charsets.ISO_8859_1).contains("PLAINMARK"))
        store.bind("a", "PLAINMARK", HOME)
        assertNotEquals(first.toList(), files().single().readBytes().toList())
    }

    @Test
    fun statusShowsAtMostTheLastFourCharacters() {
        assertEquals(CredentialStatus.Empty, store.status("a"))
        store.bind("a", "sk-abcdef", HOME)
        assertEquals(CredentialStatus.Filled("cdef", HOME), store.status("a"))
        store.bind("a", "abcd", HOME)
        assertEquals(CredentialStatus.Filled("", HOME), store.status("a"))
        assertFalse(CredentialStatus.Filled("cdef", HOME).toString().contains("sk-"))
    }

    @Test
    fun blankValuesAndClearingBothMeanNotFilled() {
        store.bind("a", "value", HOME)
        assertTrue(store.bind("a", "   ", HOME))
        assertNull(store.value("a"))
        assertTrue(files().isEmpty())
        store.bind("a", "value", HOME)
        store.clear("a")
        assertEquals(CredentialStatus.Empty, store.status("a"))
    }

    @Test
    fun aKeyIsRevealedOnlyToTheOriginItWasSavedFor() {
        store.bind("a", "value-123456", HOME)

        assertTrue(store.revealForTransport("a", "http://api.example.com:443") === Revealed.OtherOrigin)
        assertTrue(store.revealForTransport("a", "https://api.example.com:8443") === Revealed.OtherOrigin)
        assertTrue(store.revealForTransport("missing", HOME) === Revealed.Absent)
        assertEquals("value-123456", store.value("a"))
    }

    @Test
    fun aKeyStoredWithoutAnOriginIsRevealedNowhereUntilConfirmed() {
        directory.mkdirs()
        File(directory, "a").writeBytes(cipher.seal("value-123456".toByteArray(), "a".toByteArray()))

        assertEquals(CredentialStatus.Filled("3456", null), store.status("a"))
        assertTrue(store.revealForTransport("a", HOME) === Revealed.OtherOrigin)

        assertTrue(store.rebind("a", HOME))
        assertEquals("value-123456", store.value("a"))
    }

    @Test
    fun confirmingAnEmptySlotStoresNothing() {
        assertFalse(store.rebind("a", HOME))
        assertTrue(files().isEmpty())
    }

    @Test
    fun aLostKeyMeansNotFilledAndAsksToRefill() {
        store.bind("a", "value-123456", HOME)
        val moved = CredentialStore(directory, SoftwareCipher())
        assertNull(moved.value("a"))
        assertEquals(CredentialStatus.Unreadable, moved.status("a"))
        assertTrue(moved.bind("a", "again-123456", HOME))
        assertEquals("again-123456", moved.value("a"))
    }

    @Test
    fun damagedOrMisplacedCiphertextIsUnreadable() {
        store.bind("a", "value-123456", HOME)
        store.bind("b", "other-123456", HOME)
        val (a, b) = files()
        b.writeBytes(a.readBytes())
        assertEquals(CredentialStatus.Unreadable, store.status("b"))
        a.writeBytes(byteArrayOf(1))
        assertEquals(CredentialStatus.Unreadable, store.status("a"))
        a.writeBytes(ByteArray(0))
        assertEquals(CredentialStatus.Unreadable, store.status("a"))
    }

    @Test
    fun anUnavailableKeystoreRefusesToSaveAndWritesNothing() {
        val broken = CredentialStore(
            directory,
            object : AesGcmCipher() {
                override fun sealingKey(): SecretKey = throw GeneralSecurityException("no keystore")
                override fun openingKey(): SecretKey = throw GeneralSecurityException("no keystore")
            }
        )
        assertFalse(broken.bind("a", "value", HOME))
        assertTrue(files().isEmpty())
    }

    @Test
    fun theAndroidKeystoreCipherDoesNotFallBackToPlaintextWhereThereIsNoKeystore() {
        val store = CredentialStore(directory, KeystoreCipher())
        assertFalse(store.bind("a", "value", HOME))
        assertTrue(files().isEmpty())
    }

    @Test
    fun ciphertextLivesInTheDirectoryAndroidNeverBacksUp() {
        val context = object : ContextWrapper(null) {
            override fun getApplicationContext(): Context = this
            override fun getNoBackupFilesDir(): File = folder.root
        }
        CredentialStore.directory(context).let { assertEquals(File(folder.root, "credentials"), it) }
    }

    @Test(expected = IllegalArgumentException::class)
    fun identifiersCannotEscapeTheDirectory() {
        store.bind("../x", "value", HOME)
    }

    private class DamagedKeyCipher : AesGcmCipher() {
        private var key: SecretKey = SecretKeySpec(ByteArray(5), "AES")
        var discarded = 0

        override fun sealingKey(): SecretKey = key

        override fun openingKey(): SecretKey = key

        override fun isPermanentlyUnusable(failure: Exception) = true

        override fun discardKey() {
            discarded++
            key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        }
    }

    private inner class FlakyCipher : AesGcmCipher() {
        private val key = newKey()
        var failures = 0
        var discarded = 0

        override fun sealingKey(): SecretKey {
            if (failures > 0) {
                failures--
                throw InvalidKeyException("keystore busy")
            }
            return key
        }

        override fun openingKey(): SecretKey = key

        override fun discardKey() {
            discarded++
        }
    }

    @Test
    fun aKeystoreThatFailsOnceSavesOnTheSecondTry() {
        val flaky = FlakyCipher()
        val store = CredentialStore(directory, flaky)
        flaky.failures = 1

        assertTrue(store.bind("a", "PLAINMARK", HOME))
        assertEquals("PLAINMARK", store.value("a"))
        assertEquals(0, flaky.discarded)
    }

    @Test
    fun aKeystoreThatKeepsFailingWithoutAPermanentCauseKeepsTheKeyAndTheOtherSecrets() {
        val flaky = FlakyCipher()
        val store = CredentialStore(directory, flaky)
        assertTrue(store.bind("b", "OTHERMARK", HOME))
        flaky.failures = 2

        assertFalse(store.bind("a", "PLAINMARK", HOME))
        assertEquals(0, flaky.discarded)
        assertEquals("OTHERMARK", store.value("b"))
        assertEquals(listOf("b"), files().map { it.name })
    }

    @Test
    fun fillingInAgainReplacesAKeyThatCanNoLongerEncrypt() {
        val damaged = DamagedKeyCipher()
        val store = CredentialStore(directory, damaged)

        assertTrue(store.bind("a", "PLAINMARK", HOME))
        assertEquals("PLAINMARK", store.value("a"))
        assertEquals(1, damaged.discarded)
    }

    @Test
    fun cipherRoundTripBindsTheContext() {
        val sealed = cipher.seal("v".toByteArray(), "one".toByteArray())
        assertEquals("v", String(cipher.open(sealed, "one".toByteArray())))
        val spec = GCMParameterSpec(128, sealed.copyOfRange(2, 2 + sealed[1]))
        val plain = Cipher.getInstance("AES/GCM/NoPadding")
        plain.init(Cipher.DECRYPT_MODE, cipher.openingKey(), spec)
        plain.updateAAD("one".toByteArray())
        assertEquals("v", String(plain.doFinal(sealed.copyOfRange(2 + sealed[1], sealed.size))))
    }
}
