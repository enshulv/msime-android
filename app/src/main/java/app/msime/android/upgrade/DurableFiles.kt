package app.msime.android.upgrade

import android.system.Os
import android.system.OsConstants
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

internal fun writeWholeDurably(destination: File, content: ByteArray, suffix: String = ".part") {
    destination.parentFile?.mkdirs()
    val partial = File(destination.path + suffix)
    FileOutputStream(partial).use {
        it.write(content)
        it.fd.sync()
    }
    if (!partial.renameTo(destination)) throw IOException("rename")
    syncDirectory(destination.parentFile)
}

private fun syncDirectory(directory: File?) {
    if (directory == null) return
    runCatching {
        val descriptor = Os.open(directory.path, OsConstants.O_RDONLY, 0)
        try {
            Os.fsync(descriptor)
        } finally {
            Os.close(descriptor)
        }
    }
}
