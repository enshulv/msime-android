package app.msime.android.credentials

import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CredentialEditorTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val key: SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    private val store by lazy {
        CredentialStore(
            folder.root,
            object : AesGcmCipher() {
                override fun sealingKey(): SecretKey = key
                override fun openingKey(): SecretKey = key
            }
        )
    }

    @Test
    fun theEditorSavesShowsAndClearsButCannotBeTurnedIntoAReader() {
        val editor: CredentialEditor = store.editor()
        assertFalse((editor as Any) is CredentialStore)
        assertTrue(editor.save("a", "sk-123456"))
        assertEquals(CredentialStatus.Filled("3456"), editor.status("a"))
        assertEquals("sk-123456", store.read("a"))
        editor.clear("a")
        assertEquals(CredentialStatus.Empty, editor.status("a"))
    }
}
