package app.msime.android.packs

import android.system.Os
import android.system.OsConstants
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files

internal fun copyTree(source: File, destination: File) {
    if (!destination.isDirectory && !destination.mkdirs()) throw IOException("mkdir")
    for (file in source.listFiles() ?: throw IOException("list")) {
        if (Files.isSymbolicLink(file.toPath())) continue
        val copy = File(destination, file.name)
        if (file.isDirectory) copyTree(file, copy) else file.copyTo(copy)
    }
}

internal fun syncTree(directory: File) {
    for (file in directory.listFiles().orEmpty()) {
        if (file.isDirectory) syncTree(file) else FileOutputStream(file, true).use { it.fd.sync() }
    }
    syncDirectory(directory)
}

internal fun syncDirectory(directory: File) {
    runCatching {
        val descriptor = Os.open(directory.path, OsConstants.O_RDONLY, 0)
        try {
            Os.fsync(descriptor)
        } finally {
            Os.close(descriptor)
        }
    }
}

internal fun writeDurably(destination: File, content: ByteArray) {
    destination.parentFile?.mkdirs()
    val partial = File(destination.path + ".tmp")
    FileOutputStream(partial).use {
        it.write(content)
        it.fd.sync()
    }
    if (!partial.renameTo(destination)) throw IOException("rename")
    destination.parentFile?.let(::syncDirectory)
}
