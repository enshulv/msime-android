package app.msime.android.services.sync

import java.io.File
import java.security.SecureRandom

internal val DEVICE_ID = Regex("[0-9a-f]{32}")

internal class DeviceIdentity(private val file: File) {
    @Synchronized
    fun id(): String {
        if (file.isFile) {
            val stored = file.readText()
            if (DEVICE_ID.matches(stored)) return stored
        }
        val created = hex(ByteArray(16).also { SecureRandom().nextBytes(it) })
        file.parentFile?.mkdirs()
        file.writeText(created)
        return created
    }
}
