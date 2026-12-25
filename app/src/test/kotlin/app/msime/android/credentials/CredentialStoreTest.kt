package app.msime.android.credentials

import android.content.Context
import android.content.ContextWrapper
import java.io.File
import java.security.GeneralSecurityException
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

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
    fun onlyCiphertextReachesTheDiskAndEveryWriteUsesAFreshVector() {
        store.save("a", "PLAINMARK")
        val first = files().single().readBytes()
        assertFalse(String(first, Charsets.ISO_8859_1).contains("PLAINMARK"))
        store.save("a", "PLAINMARK")
        assertNotEquals(first.toList(), files().single().readBytes().toList())
    }

    @Test
    fun statusShowsAtMostTheLastFourCharacters() {
        assertEquals(CredentialStatus.Empty, store.status("a"))
        store.save("a", "sk-abcdef")
        assertEquals(CredentialStatus.Filled("cdef"), store.status("a"))
        store.save("a", "abcd")
        assertEquals(CredentialStatus.Filled(""), store.status("a"))
        assertFalse(CredentialStatus.Filled("cdef").toString().contains("sk-"))
    }

    @Test
    fun aLostKeyMeansNotFilledAndAsksToRefill() {
        store.save("a", "value-123456")
        val moved = CredentialStore(directory, SoftwareCipher())
        assertNull(moved.read("a"))
        assertEquals(CredentialStatus.Unreadable, moved.status("a"))
        assertTrue(moved.save("a", "again-123456"))
        assertEquals("again-123456", moved.read("a"))
    }

    @Test
    fun damagedOrMisplacedCiphertextIsUnreadable() {
        store.save("a", "value-123456")
        store.save("b", "other-123456")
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
        assertFalse(broken.save("a", "value"))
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
        store.save("../x", "value")
    }
}
