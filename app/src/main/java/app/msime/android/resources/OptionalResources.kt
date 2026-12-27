/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.resources

import app.msime.android.net.Cancellation
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executor
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

enum class FetchResult { DONE, FAILED, TOO_LARGE, CANCELLED }

fun interface ResourceFetcher {
    fun fetch(url: String, target: File, cancellation: Cancellation, progress: (Long) -> Unit): FetchResult
}

private const val CURRENT = "current"
private const val GENERATION = "g"
private const val STAGING = "staging"
private const val CONTENT = "content"
private const val BUNDLE = "bundle"
private const val LICENCE_FILE = "COPYING"

private class Counted(input: InputStream, private val consumed: (Long) -> Unit) : FilterInputStream(input) {
    private var total = 0L

    override fun read(): Int = super.read().also { if (it >= 0) count(1) }

    override fun read(into: ByteArray, offset: Int, length: Int): Int =
        super.read(into, offset, length).also { if (it > 0) count(it) }

    private fun count(bytes: Int) {
        total += bytes
        consumed(total)
    }
}

class OptionalResources(
    private val root: File,
    val catalog: List<ResourceSpec>,
    private val fetcher: ResourceFetcher,
    private val metered: () -> Boolean,
    private val deliver: Executor,
    private val worker: Executor,
    private val usableSpace: (File) -> Long = File::getUsableSpace
) {
    private class Job(private val bytes: Long) {
        val cancellation = Cancellation()

        @Volatile
        var progress: ResourceState = ResourceState.Downloading(0, bytes)
            private set

        fun received(count: Long) {
            progress = ResourceState.Downloading(count, bytes)
        }

        fun unpacking(done: Long, total: Long) {
            progress = ResourceState.Unpacking(done, total)
        }

        fun stopIfCancelled() {
            if (cancellation.cancelled) throw IOException("cancelled")
        }
    }

    private data class Stamp(val path: String, val bytes: Long, val modified: Long)

    private val verdicts = ConcurrentHashMap<Stamp, Boolean>()
    private val fingerprints = ConcurrentHashMap<Stamp, String>()
    private val running = ConcurrentHashMap<String, Job>()
    private val listeners = ConcurrentHashMap<String, CopyOnWriteArrayList<() -> Unit>>()
    private val commit = Any()

    init {
        catalog.forEach { sweep(directory(it.id)) }
    }

    fun ready(id: String): ReadyResource? {
        val spec = spec(id)
        val record = try {
            File(directory(id), CURRENT).readLines()
        } catch (e: IOException) {
            return null
        }
        if (record.size < 2) return null
        val ready = ReadyResource(File(directory(id), record[0]), record[1])
        return ready.takeIf { spec.requiredFiles.all { ready.file(it).isFile } }
    }

    fun state(id: String): ResourceState {
        running[id]?.let { return it.progress }
        val ready = ready(id) ?: return ResourceState.Absent
        val loaded = ready.file(spec(id).requiredFiles.first())
        if (verdicts[stamp(loaded)] == false) return ResourceState.Unavailable
        return ResourceState.Installed(ready.version, size(ready))
    }

    fun verify(id: String, file: File): Boolean {
        val stamp = stamp(file)
        verdicts[stamp]?.let { return it }
        val matches = try {
            digest(file.inputStream()) == spec(id).sha256
        } catch (e: IOException) {
            return false
        }
        verdicts[stamp] = matches
        return matches
    }

    fun usableFiles(id: String): List<File> {
        val spec = spec(id)
        val ready = ready(id) ?: return emptyList()
        if (spec.verifiedBeforeLoad && !verify(id, ready.file(spec.requiredFiles.first()))) return emptyList()
        return ready.directory.listFiles().orEmpty().filter { it.isFile }.sortedBy { it.name }
    }

    fun fingerprint(id: String): String? {
        val files = usableFiles(id).ifEmpty { return null }
        val listed = files.joinToString("") { file ->
            "${file.name}:${fingerprints.computeIfAbsent(stamp(file)) { digest(file.inputStream()) }}\n"
        }
        return digest(listed.byteInputStream())
    }

    fun fileNames(id: String): List<String> = when (val unpack = spec(id).unpack) {
        is Unpack.Single -> listOf(unpack.fileName)
        is Unpack.Zip -> unpack.members.map { it.fileName }
        is Unpack.TarBz2 -> unpack.fileNames
    }

    fun unpackedLimit(id: String): Long {
        val spec = spec(id)
        return when (val unpack = spec.unpack) {
            is Unpack.Single -> if (spec.importRule == ImportRule.PASSES_CHECK) spec.sizeLimit else spec.bytes
            is Unpack.Zip -> spec.sizeLimit * unpack.members.size
            is Unpack.TarBz2 -> unpack.unpackedLimit
        }
    }

    fun installCopies(id: String): Int = if (spec(id).unpack is Unpack.Zip) 3 else 2

    fun installUnpacked(id: String, source: File): InstallResult = when (val unpack = spec(id).unpack) {
        is Unpack.Single -> importFile(id, File(source, unpack.fileName))
        is Unpack.Zip -> importFile(id, bundle(unpack, source))
        is Unpack.TarBz2 -> adopt(spec(id), unpack, source)
    }

    fun check(id: String) {
        val spec = spec(id)
        if (!spec.verifiedBeforeLoad) return
        val file = ready(id)?.file(spec.requiredFiles.first()) ?: return
        worker.execute { verify(id, file) }
    }

    fun sizeBytes(id: String): Long = ready(id)?.let(::size) ?: 0

    fun licenceText(id: String): String? = ready(id)?.file(LICENCE_FILE)?.takeIf { it.isFile }?.readText()

    fun observe(id: String, listener: () -> Unit): AutoCloseable {
        val registered = listeners.getOrPut(id) { CopyOnWriteArrayList() }
        registered.add(listener)
        return AutoCloseable { registered.remove(listener) }
    }

    fun download(id: String, meteredAllowed: Boolean, onDone: (InstallResult) -> Unit) {
        val spec = spec(id)
        val url = spec.url
        val refusal = when {
            url == null -> InstallResult.NO_SOURCE
            metered() && !meteredAllowed -> InstallResult.NEEDS_METERED_CONSENT
            !hasSpaceFor(spec) -> InstallResult.NO_SPACE
            else -> null
        }
        val job = Job(spec.bytes)
        if (url == null || refusal != null || running.putIfAbsent(id, job) != null) {
            deliver.execute { onDone(refusal ?: InstallResult.BUSY) }
            return
        }
        worker.execute {
            val result = attempt(id, job) { staging -> fetch(spec, url, staging, job) }
            deliver.execute { onDone(result) }
        }
    }

    fun import(id: String, input: InputStream): InstallResult {
        val spec = spec(id)
        val job = Job(spec.bytes)
        if (running.putIfAbsent(id, job) != null) return InstallResult.BUSY
        return attempt(id, job) { staging ->
            val incoming = File(staging, "incoming")
            val anyContent = spec.importRule == ImportRule.PASSES_CHECK
            val limit = if (anyContent) spec.sizeLimit else spec.bytes
            when {
                !copyWithinLimit(input, incoming, limit, job, job::received) -> InstallResult.TOO_LARGE
                !anyContent && sha256(incoming, job) != spec.sha256 -> InstallResult.DIGEST_MISMATCH
                else -> publish(spec, incoming, staging, job)
            }
        }
    }

    private fun importFile(id: String, file: File): InstallResult =
        if (file.isFile) file.inputStream().use { import(id, it) } else InstallResult.INVALID

    private fun bundle(layout: Unpack.Zip, source: File): File {
        val archive = File(source, BUNDLE)
        archive.outputStream().use { file ->
            ZipOutputStream(file).use { zip ->
                for (member in layout.members) {
                    val part = File(source, member.fileName).takeIf { it.isFile } ?: continue
                    zip.putNextEntry(ZipEntry(BUNDLE + member.suffix))
                    part.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
        }
        return archive
    }

    private fun adopt(spec: ResourceSpec, layout: Unpack.TarBz2, source: File): InstallResult {
        val job = Job(spec.bytes)
        if (running.putIfAbsent(spec.id, job) != null) return InstallResult.BUSY
        return attempt(spec.id, job) { staging -> adoptInto(spec, layout, source, staging, job) }
    }

    private fun adoptInto(
        spec: ResourceSpec,
        layout: Unpack.TarBz2,
        source: File,
        staging: File,
        job: Job
    ): InstallResult {
        val content = File(staging, CONTENT)
        if (!content.mkdirs()) return InstallResult.STORAGE
        for (name in layout.fileNames) {
            val from = File(source, name)
            if (!from.isFile) return InstallResult.INVALID
            val to = File(content, name)
            val fits = from.inputStream().use { copyWithinLimit(it, to, spec.sizeLimit, job) }
            if (!fits) return InstallResult.TOO_LARGE
            if (sha256(to, job) != layout.digests[name]) return InstallResult.DIGEST_MISMATCH
        }
        return seal(spec, content, staging, job)
    }

    fun cancel(id: String) {
        running[id]?.cancellation?.cancel()
    }

    fun delete(id: String) {
        val removed = synchronized(commit) {
            cancel(id)
            val installed = File(directory(id), CURRENT).delete()
            directory(id).listFiles()?.forEach {
                if (it.name.startsWith(GENERATION) || !running.containsKey(id)) it.deleteRecursively()
            }
            installed
        }
        if (removed) tell(id)
    }

    private fun spec(id: String) = requireNotNull(catalog.firstOrNull { it.id == id }) { "unknown resource $id" }

    private fun directory(id: String) = File(root, id)

    private fun sweep(home: File) {
        val record = File(home, CURRENT)
        val kept = if (!record.exists()) {
            emptySet()
        } else {
            val generation = try {
                record.readLines().firstOrNull()
            } catch (e: IOException) {
                return
            }
            setOf(CURRENT, generation)
        }
        home.listFiles()?.filterNot { it.name in kept }?.forEach { it.deleteRecursively() }
    }

    private fun size(ready: ReadyResource): Long =
        ready.directory.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    private fun hasSpaceFor(spec: ResourceSpec): Boolean {
        root.mkdirs()
        val needed = when (val unpack = spec.unpack) {
            is Unpack.Single -> spec.bytes
            is Unpack.Zip -> spec.bytes * 2
            is Unpack.TarBz2 -> spec.bytes + unpack.unpackedLimit
        }
        return usableSpace(root) >= needed
    }

    private fun attempt(id: String, job: Job, install: (File) -> InstallResult): InstallResult {
        var staging: File? = null
        val result = try {
            val created = File(directory(id), "$STAGING-${System.nanoTime()}")
            staging = created
            if (!created.mkdirs()) InstallResult.STORAGE else install(created)
        } catch (e: IOException) {
            when {
                job.cancellation.cancelled -> InstallResult.CANCELLED
                e is ZipException -> InstallResult.INVALID
                else -> InstallResult.STORAGE
            }
        } catch (e: RuntimeException) {
            InstallResult.INVALID
        } finally {
            staging?.deleteRecursively()
            running.remove(id, job)
        }
        if (result == InstallResult.INSTALLED) tell(id)
        return result
    }

    private fun fetch(spec: ResourceSpec, url: String, staging: File, job: Job): InstallResult {
        if (job.cancellation.cancelled) return InstallResult.CANCELLED
        val incoming = File(staging, "incoming")
        var oversized = false
        val fetched = fetcher.fetch(url, incoming, job.cancellation) {
            job.received(it)
            if (it > spec.bytes) {
                oversized = true
                job.cancellation.cancel()
            }
        }
        return when {
            oversized || fetched == FetchResult.TOO_LARGE -> InstallResult.DOWNLOAD_TOO_LARGE
            job.cancellation.cancelled || fetched == FetchResult.CANCELLED -> InstallResult.CANCELLED
            fetched == FetchResult.FAILED -> InstallResult.NETWORK
            sha256(incoming, job) != spec.sha256 -> InstallResult.DIGEST_MISMATCH
            else -> publish(spec, incoming, staging, job)
        }
    }

    private fun publish(spec: ResourceSpec, incoming: File, staging: File, job: Job): InstallResult {
        val content = File(staging, CONTENT)
        if (!content.mkdirs()) return InstallResult.STORAGE
        val length = incoming.length()
        job.unpacking(length, length * 2)
        val failure = when (val unpack = spec.unpack) {
            is Unpack.Single -> move(incoming, File(content, unpack.fileName))
            is Unpack.Zip -> unpack(unpack, incoming, content, spec.sizeLimit, job)
            is Unpack.TarBz2 -> unpack(unpack, incoming, content, spec.sizeLimit, job)
        }
        return failure ?: seal(spec, content, staging, job)
    }

    private fun seal(spec: ResourceSpec, content: File, staging: File, job: Job): InstallResult {
        if (!spec.requiredFiles.all { File(content, it).isFile }) return InstallResult.INVALID
        if (!spec.check(File(content, spec.requiredFiles.first()))) return InstallResult.INVALID
        return synchronized(commit) {
            if (job.cancellation.cancelled) InstallResult.CANCELLED else switchTo(spec, content, staging)
        }
    }

    private fun switchTo(spec: ResourceSpec, content: File, staging: File): InstallResult {
        val home = directory(spec.id)
        val generation = File(home, "$GENERATION${System.nanoTime()}")
        Files.move(content.toPath(), generation.toPath())
        val record = File(staging, CURRENT)
        record.writeText("${generation.name}\n${spec.version}\n")
        Files.move(record.toPath(), File(home, CURRENT).toPath(), StandardCopyOption.ATOMIC_MOVE)
        val kept = setOf(CURRENT, generation.name, staging.name)
        home.listFiles()?.filterNot { it.name in kept }?.forEach { it.deleteRecursively() }
        return InstallResult.INSTALLED
    }

    private fun move(from: File, to: File): InstallResult? {
        Files.move(from.toPath(), to.toPath())
        return null
    }

    private fun consuming(archive: File, job: Job): InputStream {
        val length = archive.length()
        return Counted(archive.inputStream()) { job.unpacking(length + it, length * 2) }
    }

    private fun unpack(layout: Unpack.Zip, archive: File, content: File, limit: Long, job: Job): InstallResult? {
        if (!isZip(archive)) return move(archive, File(content, layout.members.first { it.required }.fileName))
        ZipInputStream(consuming(archive, job)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: return null
                val name = entry.name.substringAfterLast('/')
                val member = layout.members.firstOrNull { name.endsWith(it.suffix) } ?: continue
                val target = File(content, member.fileName)
                if (!target.exists() && !copyWithinLimit(zip, target, limit, job)) return InstallResult.TOO_LARGE
            }
        }
    }

    private fun unpack(layout: Unpack.TarBz2, archive: File, content: File, limit: Long, job: Job): InstallResult? {
        val input = consuming(archive, job)
        val complete = extractTarBz2(input, content, limit, layout.unpackedLimit, job::stopIfCancelled) { entry ->
            entry.substringAfterLast('/').takeIf { it in layout.fileNames }
        }
        return if (complete) null else InstallResult.TOO_LARGE
    }

    private fun isZip(file: File): Boolean = file.inputStream().use { it.read() == 'P'.code && it.read() == 'K'.code }

    private fun copyWithinLimit(
        input: InputStream,
        target: File,
        limit: Long,
        job: Job,
        copied: (Long) -> Unit = {}
    ): Boolean {
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        target.outputStream().use { output ->
            while (true) {
                job.stopIfCancelled()
                val count = input.read(buffer)
                if (count == -1) return true
                total += count
                if (total > limit) return false
                output.write(buffer, 0, count)
                copied(total)
            }
        }
    }

    private fun sha256(file: File, job: Job): String {
        val length = file.length()
        return digest(Counted(file.inputStream()) { job.unpacking(it, length * 2) }, job::stopIfCancelled)
    }

    private fun digest(source: InputStream, between: () -> Unit = {}): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        source.use { input ->
            while (true) {
                between()
                val count = input.read(buffer)
                if (count == -1) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun stamp(file: File) = Stamp(file.path, file.length(), file.lastModified())

    private fun tell(id: String) {
        listeners[id]?.forEach { deliver.execute(it) }
    }
}
