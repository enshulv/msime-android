package app.msime.android.packs

import java.io.File
import java.io.RandomAccessFile
import java.util.zip.CRC32
import java.util.zip.DataFormatException
import java.util.zip.Inflater

private const val LARGEST_ARCHIVE = 80L * 1024 * 1024
internal const val MOST_ENTRIES = 64
internal const val LARGEST_FILE = 16L * 1024 * 1024
internal const val LARGEST_TOTAL = 66L * 1024 * 1024
private const val EXTENSION = ".zip"

private const val END_SIGNATURE = 0x06054b50
private const val CENTRAL_SIGNATURE = 0x02014b50
private const val LOCAL_SIGNATURE = 0x04034b50
private const val END_LENGTH = 22
private const val CENTRAL_LENGTH = 46
private const val LOCAL_LENGTH = 30
private const val LONGEST_COMMENT = 0xffff
private const val ZIP64 = 0xffffffffL
private const val ENCRYPTED = 1
private const val STORED = 0
private const val DEFLATED = 8
private const val FILE_TYPE = 0xF000
private const val SYMLINK = 0xA000
private const val CHUNK = 64 * 1024

private class Entry(
    val name: String,
    val method: Int,
    val flags: Int,
    val crc: Long,
    val compressed: Long,
    val size: Long,
    val mode: Int,
    val offset: Long
)

object PackArchive {
    fun extract(archive: File, fileName: String, target: File) {
        if (!fileName.lowercase().endsWith(EXTENSION)) refuse(PackProblem.NOT_ZIP, fileName)
        if (archive.length() > LARGEST_ARCHIVE) refuse(PackProblem.ARCHIVE_TOO_LARGE)
        RandomAccessFile(archive, "r").use { zip ->
            val files = layOut(checked(entries(zip)))
            if (!target.isDirectory && !target.mkdirs()) refuse(PackProblem.NOT_STORED)
            for ((name, entry) in files) unpack(zip, entry, File(target, name))
        }
    }

    private fun entries(zip: RandomAccessFile): List<Entry> {
        val end = endRecord(zip)
        val total = end.u16(10)
        val size = end.u32(12)
        val start = end.u32(16)
        if (total > MOST_ENTRIES) refuse(PackProblem.TOO_MANY_ENTRIES)
        if (end.u16(4) != 0 || start == ZIP64 || start + size > zip.length()) refuse(PackProblem.ARCHIVE_DAMAGED)
        val directory = zip.bytes(start, size.toInt())
        var at = 0
        return List(total) {
            if (at + CENTRAL_LENGTH > directory.size || directory.u32(at) != CENTRAL_SIGNATURE.toLong()) {
                refuse(PackProblem.ARCHIVE_DAMAGED)
            }
            val nameLength = directory.u16(at + 28)
            val next = at + CENTRAL_LENGTH + nameLength + directory.u16(at + 30) + directory.u16(at + 32)
            if (next > directory.size) refuse(PackProblem.ARCHIVE_DAMAGED)
            val entry = Entry(
                name = String(directory, at + CENTRAL_LENGTH, nameLength, Charsets.UTF_8),
                method = directory.u16(at + 10),
                flags = directory.u16(at + 8),
                crc = directory.u32(at + 16),
                compressed = directory.u32(at + 20),
                size = directory.u32(at + 24),
                mode = (directory.u32(at + 38) ushr 16).toInt(),
                offset = directory.u32(at + 42)
            )
            at = next
            entry
        }
    }

    private fun endRecord(zip: RandomAccessFile): ByteArray {
        val length = zip.length()
        val tail = minOf(length, (END_LENGTH + LONGEST_COMMENT).toLong()).toInt()
        val bytes = zip.bytes(length - tail, tail)
        val found = (tail - END_LENGTH downTo 0).firstOrNull {
            bytes.u32(it) == END_SIGNATURE.toLong() && it + END_LENGTH + bytes.u16(it + 20) == tail
        } ?: refuse(PackProblem.ARCHIVE_DAMAGED)
        return bytes.copyOfRange(found, tail)
    }

    private fun checked(entries: List<Entry>): List<Entry> {
        val seen = HashSet<String>()
        var total = 0L
        for (entry in entries) {
            val path = entry.name.replace('\\', '/')
            val segments = path.split('/')
            val unsafe = path.isEmpty() || path.startsWith("/") || ':' in path || ".." in segments ||
                path.any { it.isISOControl() }
            if (unsafe) refuse(PackProblem.ENTRY_NAME, entry.name)
            if (entry.mode and FILE_TYPE == SYMLINK) refuse(PackProblem.SYMLINK, entry.name)
            if (!seen.add(path.removeSuffix("/"))) refuse(PackProblem.DUPLICATE_ENTRY, entry.name)
            if (entry.size > LARGEST_FILE) refuse(PackProblem.FILE_TOO_LARGE, entry.name)
            total += entry.size
            if (total > LARGEST_TOTAL) refuse(PackProblem.TOTAL_TOO_LARGE)
        }
        return entries
    }

    private fun layOut(entries: List<Entry>): List<Pair<String, Entry>> {
        val kept = entries.map { it.name.replace('\\', '/') to it }.filterNot { (path, _) -> ignored(path) }
        val files = kept.filterNot { (path, _) -> path.endsWith("/") }
        val folders = files.map { (path, _) -> path.substringBeforeLast('/', "") }.toSet()
        if (folders.size > 1) refuse(PackProblem.NESTED_DIRECTORY, folders.first { it.isNotEmpty() })
        val folder = folders.singleOrNull().orEmpty()
        if ('/' in folder) refuse(PackProblem.NESTED_DIRECTORY, folder)
        val stray = kept.map { it.first }.firstOrNull { it.endsWith("/") && it != "$folder/" }
        if (stray != null) refuse(PackProblem.NESTED_DIRECTORY, stray)
        return files.map { (path, entry) -> path.substringAfterLast('/') to entry }
    }

    private fun ignored(path: String): Boolean =
        path.substringBefore('/') == "__MACOSX" || path.split('/').any { it.startsWith(".") }

    private fun unpack(zip: RandomAccessFile, entry: Entry, destination: File) {
        if (entry.flags and ENCRYPTED != 0) refuse(PackProblem.ARCHIVE_DAMAGED, entry.name)
        if (entry.method != STORED && entry.method != DEFLATED) refuse(PackProblem.ARCHIVE_DAMAGED, entry.name)
        if (entry.offset + LOCAL_LENGTH > zip.length()) refuse(PackProblem.ARCHIVE_DAMAGED, entry.name)
        val header = zip.bytes(entry.offset, LOCAL_LENGTH)
        if (header.u32(0) != LOCAL_SIGNATURE.toLong()) refuse(PackProblem.ARCHIVE_DAMAGED, entry.name)
        val data = entry.offset + LOCAL_LENGTH + header.u16(26) + header.u16(28)
        if (data + entry.compressed > zip.length()) refuse(PackProblem.ARCHIVE_DAMAGED, entry.name)
        if (entry.method == STORED && entry.compressed != entry.size) refuse(PackProblem.SIZE_MISMATCH, entry.name)
        if (destination.exists()) refuse(PackProblem.DUPLICATE_ENTRY, entry.name)
        val crc = CRC32()
        destination.outputStream().use { output ->
            val sink = Sink(entry) { bytes, count ->
                crc.update(bytes, 0, count)
                output.write(bytes, 0, count)
            }
            zip.seek(data)
            if (entry.method == STORED) copy(zip, entry, sink) else inflate(zip, entry, sink)
            if (sink.written != entry.size) refuse(PackProblem.SIZE_MISMATCH, entry.name)
        }
        if (crc.value != entry.crc) refuse(PackProblem.ARCHIVE_DAMAGED, entry.name)
    }

    private class Sink(private val entry: Entry, private val accept: (ByteArray, Int) -> Unit) {
        var written = 0L
            private set

        fun take(bytes: ByteArray, count: Int) {
            written += count
            if (written > entry.size) refuse(PackProblem.SIZE_MISMATCH, entry.name)
            accept(bytes, count)
        }
    }

    private fun copy(zip: RandomAccessFile, entry: Entry, sink: Sink) {
        val buffer = ByteArray(CHUNK)
        var left = entry.compressed
        while (left > 0) {
            val count = minOf(left, CHUNK.toLong()).toInt()
            zip.readFully(buffer, 0, count)
            left -= count
            sink.take(buffer, count)
        }
    }

    private fun inflate(zip: RandomAccessFile, entry: Entry, sink: Sink) {
        val inflater = Inflater(true)
        try {
            val input = ByteArray(CHUNK)
            val output = ByteArray(CHUNK)
            var left = entry.compressed
            while (!inflater.finished()) {
                if (inflater.needsInput() && left > 0) {
                    val count = minOf(left, CHUNK.toLong()).toInt()
                    zip.readFully(input, 0, count)
                    left -= count
                    inflater.setInput(input, 0, count)
                }
                val count = inflater.inflate(output)
                if (count == 0 && !inflater.finished() && !(inflater.needsInput() && left > 0)) {
                    refuse(PackProblem.ARCHIVE_DAMAGED, entry.name)
                }
                sink.take(output, count)
            }
        } catch (error: DataFormatException) {
            refuse(PackProblem.ARCHIVE_DAMAGED, entry.name)
        } finally {
            inflater.end()
        }
    }
}

private fun RandomAccessFile.bytes(at: Long, count: Int): ByteArray {
    if (at < 0 || count < 0 || at + count > length()) refuse(PackProblem.ARCHIVE_DAMAGED)
    seek(at)
    return ByteArray(count).also(::readFully)
}

private fun ByteArray.u16(at: Int): Int = (this[at].toInt() and 0xff) or ((this[at + 1].toInt() and 0xff) shl 8)

private fun ByteArray.u32(at: Int): Long = u16(at).toLong() or (u16(at + 2).toLong() shl 16)
