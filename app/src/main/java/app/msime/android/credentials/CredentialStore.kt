package app.msime.android.credentials

import android.content.Context
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

sealed interface CredentialStatus {
    object Empty : CredentialStatus

    object Unreadable : CredentialStatus

    data class Filled(val lastFour: String) : CredentialStatus
}

interface CredentialEditor {
    fun status(id: String): CredentialStatus

    fun save(id: String, value: String): Boolean

    fun clear(id: String)

    companion object {
        fun open(context: Context): CredentialEditor = CredentialStore.open(context).editor()
    }
}

class CredentialStore(private val directory: File, private val cipher: SecretCipher) : CredentialEditor {
    fun editor(): CredentialEditor = object : CredentialEditor by this {}

    @Synchronized
    override fun save(id: String, value: String): Boolean {
        val target = file(id)
        val plain = value.trim()
        if (plain.isEmpty()) {
            clear(id)
            return !target.exists()
        }
        val pending = File(directory, ".$id.tmp")
        return try {
            val sealed = cipher.seal(plain.toByteArray(), id.toByteArray())
            directory.mkdirs()
            pending.writeBytes(sealed)
            Files.move(pending.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            true
        } catch (e: Exception) {
            false
        } finally {
            pending.delete()
        }
    }

    fun read(id: String): String? {
        val source = file(id)
        if (!source.exists()) return null
        return try {
            String(cipher.open(source.readBytes(), id.toByteArray()), Charsets.UTF_8).trim().ifEmpty { null }
        } catch (e: Exception) {
            null
        }
    }

    @Synchronized
    override fun status(id: String): CredentialStatus {
        if (!file(id).exists()) return CredentialStatus.Empty
        val value = read(id) ?: return CredentialStatus.Unreadable
        return CredentialStatus.Filled(if (value.length > SHOWN) value.takeLast(SHOWN) else "")
    }

    @Synchronized
    override fun clear(id: String) {
        file(id).delete()
    }

    private fun file(id: String): File {
        require(ID.matches(id)) { "invalid credential id" }
        return File(directory, id)
    }

    companion object {
        private const val SHOWN = 4
        private val ID = Regex("[a-z0-9_][a-z0-9_.-]*")

        fun directory(context: Context): File = File(context.noBackupFilesDir, "credentials")

        fun open(context: Context): CredentialStore =
            CredentialStore(directory(context.applicationContext), KeystoreCipher())
    }
}
