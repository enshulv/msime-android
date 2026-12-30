package app.msime.android.theme

import java.io.File
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

sealed interface FontImport {
    data class Added(val choice: String) : FontImport

    data object TooLarge : FontImport

    data object Unreadable : FontImport
}

class FontLibrary(
    private val directory: File,
    private val limit: Long = LIMIT,
    private val readable: (File) -> Boolean
) {
    fun import(name: String, source: InputStream): FontImport {
        val bare = name.substringAfterLast('/').substringAfterLast('\\')
        if (!isFontName(bare)) return FontImport.Unreadable
        directory.mkdirs()
        val pending = File(directory, ".$bare.part")
        try {
            if (!copy(source, pending)) return FontImport.TooLarge
            if (!readable(pending)) return FontImport.Unreadable
            Files.move(pending.toPath(), File(directory, bare).toPath(), StandardCopyOption.REPLACE_EXISTING)
            return FontImport.Added(PREFIX + bare)
        } finally {
            pending.delete()
        }
    }

    fun file(choice: String): File? {
        if (!choice.startsWith(PREFIX)) return null
        val name = choice.removePrefix(PREFIX)
        if (!isFontName(name) || '/' in name || '\\' in name) return null
        return File(directory, name).takeIf { it.isFile }
    }

    fun choices(): List<String> =
        directory.listFiles().orEmpty().map { it.name }.filter(::isFontName).sorted().map { PREFIX + it }

    fun stamp(): List<String> =
        directory.listFiles().orEmpty().map { "${it.name} ${it.length()} ${it.lastModified()}" }.sorted()

    private fun isFontName(name: String): Boolean =
        !name.startsWith(".") && (name.endsWith(".ttf", true) || name.endsWith(".otf", true))

    private fun copy(source: InputStream, target: File): Boolean {
        val buffer = ByteArray(BUFFER)
        var total = 0L
        target.outputStream().use { sink ->
            while (true) {
                val count = source.read(buffer)
                if (count == -1) return true
                total += count
                if (total > limit) return false
                sink.write(buffer, 0, count)
            }
        }
    }

    companion object {
        const val PREFIX = "custom:"
        const val LIMIT = 20L shl 20
        private const val BUFFER = 8192
    }
}
