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
private const val DELETED = "deleted"
private const val DOWNLOADABLE = "downloadable"
private const val OWN = "own"
private const val IMPORTED = "imported"
private const val RESTORED = "restored"

enum class Origin { DOWNLOADABLE, IMPORTED, RESTORED }

private enum class Incoming { FROM_PERSON, FROM_SERVER_OWN, FROM_SERVER_OFFICIAL }

sealed interface Held {
    class Usable(val files: List<File>, val content: String, val origin: Origin) : Held

    object Broken : Held

    class Deleted(val downloadable: Boolean) : Held

    object Absent : Held
}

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

    fun held(id: String): Held {
        val record = File(directory(id), CURRENT)
        if (!record.exists()) {
            val deleted = File(directory(id), DELETED)
            return if (deleted.exists()) Held.Deleted(deleted.readText() == DOWNLOADABLE) else Held.Absent
        }
        val ready = ready(id) ?: return Held.Broken
        return try {
            usable(spec(id), ready, record.readLines())
        } catch (e: IOException) {
            Held.Broken
        }
    }

    fun contentId(digests: Map<String, String>): String = digest(
        digests.entries.sortedBy { it.key }.joinToString("") { "${it.key}:${it.value}\n" }.byteInputStream()
    )

    private fun usable(spec: ResourceSpec, ready: ReadyResource, record: List<String>): Held {
        val files = ready.directory.listFiles().orEmpty().filter { it.isFile }
        val digests = files.associate { it.name to digest(it.inputStream()) }
        val content = contentId(digests)
        val installed = record.getOrNull(2)
        if (installed != null) {
            val origin = originOf(record.getOrNull(3))
            return if (installed == content) Held.Usable(files, content, origin) else Held.Broken
        }
        if (!vouchedFor(spec, ready, digests)) return Held.Broken
        val origin = adoptedOrigin(spec, digests)
        adoptRecord(spec, ready, content, origin)
        return Held.Usable(files, content, originOf(origin))
    }

    private fun originOf(line: String?): Origin = when (line) {
        DOWNLOADABLE -> Origin.DOWNLOADABLE
        IMPORTED -> Origin.IMPORTED
        else -> Origin.RESTORED
    }

    private fun adoptedOrigin(spec: ResourceSpec, digests: Map<String, String>): String {
        val pinned = spec.importRule == ImportRule.MATCHES_DIGEST || digests[spec.requiredFiles.first()] == spec.sha256
        return if (pinned && spec.url != null) DOWNLOADABLE else RESTORED
    }

    private fun vouchedFor(spec: ResourceSpec, ready: ReadyResource, digests: Map<String, String>): Boolean {
        val first = spec.requiredFiles.first()
        val unpack = spec.unpack
        return when {
            spec.importRule == ImportRule.PASSES_CHECK -> opens(spec, ready.file(first))
            unpack is Unpack.Single -> digests[first] == spec.sha256
            unpack is Unpack.TarBz2 -> unpack.fileNames.all { digests[it] == unpack.digests[it] }
            else -> opens(spec, ready.file(first))
        }
    }

    private fun opens(spec: ResourceSpec, file: File): Boolean = try {
        spec.check(file)
    } catch (e: RuntimeException) {
        false
    }

    private fun adoptRecord(spec: ResourceSpec, ready: ReadyResource, content: String, origin: String) {
        synchronized(commit) {
            val record = File(directory(spec.id), CURRENT)
            if (record.readLines().firstOrNull() != ready.directory.name) return
            val pending = File(directory(spec.id), "$STAGING-record")
            pending.writeText(recordOf(ready.directory.name, ready.version, content, origin))
            Files.move(pending.toPath(), record.toPath(), StandardCopyOption.ATOMIC_MOVE)
        }
    }

    private fun recordOf(generation: String, version: String, content: String, origin: String) =
        "$generation\n$version\n$content\n$origin\n"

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

    fun installUnpacked(id: String, source: File, downloadable: Boolean = false): InstallResult {
        val incoming = if (downloadable) Incoming.FROM_SERVER_OFFICIAL else Incoming.FROM_SERVER_OWN
        return when (val unpack = spec(id).unpack) {
            is Unpack.Single -> importFile(id, File(source, unpack.fileName), incoming)
            is Unpack.Zip -> importFile(id, bundle(unpack, source), incoming)
            is Unpack.TarBz2 -> adopt(spec(id), unpack, source, incoming)
        }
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

    fun import(id: String, input: InputStream): InstallResult = import(id, input, Incoming.FROM_PERSON)

    private fun import(id: String, input: InputStream, from: Incoming): InstallResult {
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
                else -> publish(spec, incoming, staging, job, from)
            }
        }
    }

    private fun importFile(id: String, file: File, from: Incoming): InstallResult =
        if (file.isFile) file.inputStream().use { import(id, it, from) } else InstallResult.INVALID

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

    private fun adopt(spec: ResourceSpec, layout: Unpack.TarBz2, source: File, from: Incoming): InstallResult {
        val job = Job(spec.bytes)
        if (running.putIfAbsent(spec.id, job) != null) return InstallResult.BUSY
        return attempt(spec.id, job) { staging -> adoptInto(spec, layout, source, staging, job, from) }
    }

    private fun adoptInto(
        spec: ResourceSpec,
        layout: Unpack.TarBz2,
        source: File,
        staging: File,
        job: Job,
        from: Incoming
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
        return seal(spec, content, staging, job, origin(spec, pinned = true, from))
    }

    fun cancel(id: String) {
        running[id]?.cancellation?.cancel()
    }

    fun delete(id: String) {
        val removed = synchronized(commit) {
            cancel(id)
            val downloadable = downloadable(spec(id))
            val installed = File(directory(id), CURRENT).delete()
            directory(id).listFiles()?.forEach {
                val stale = it.name.startsWith(GENERATION) || !running.containsKey(id)
                if (stale && it.name != DELETED) it.deleteRecursively()
            }
            if (installed) {
                directory(id).mkdirs()
                File(directory(id), DELETED).writeText(if (downloadable) DOWNLOADABLE else OWN)
            }
            installed
        }
        if (removed) tell(id)
    }

    private fun downloadable(spec: ResourceSpec): Boolean {
        if (spec.url == null) return false
        if (spec.importRule == ImportRule.MATCHES_DIGEST) return true
        return try {
            when (File(directory(spec.id), CURRENT).readLines().getOrNull(3)) {
                DOWNLOADABLE -> true

                null ->
                    spec.unpack is Unpack.Single &&
                        ready(spec.id)?.file(spec.requiredFiles.first())?.let { digest(it.inputStream()) } ==
                        spec.sha256

                else -> false
            }
        } catch (e: IOException) {
            false
        }
    }

    private fun spec(id: String) = requireNotNull(catalog.firstOrNull { it.id == id }) { "unknown resource $id" }

    private fun directory(id: String) = File(root, id)

    private fun sweep(home: File) {
        val record = File(home, CURRENT)
        val kept = if (!record.exists()) {
            setOf(DELETED)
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
            else -> publish(spec, incoming, staging, job, Incoming.FROM_PERSON)
        }
    }

    private fun publish(spec: ResourceSpec, incoming: File, staging: File, job: Job, from: Incoming): InstallResult {
        val content = File(staging, CONTENT)
        if (!content.mkdirs()) return InstallResult.STORAGE
        val pinned = spec.importRule == ImportRule.MATCHES_DIGEST || sha256(incoming, job) == spec.sha256
        val length = incoming.length()
        job.unpacking(length, length * 2)
        val failure = when (val unpack = spec.unpack) {
            is Unpack.Single -> move(incoming, File(content, unpack.fileName))
            is Unpack.Zip -> unpack(unpack, incoming, content, spec.sizeLimit, job)
            is Unpack.TarBz2 -> unpack(unpack, incoming, content, spec.sizeLimit, job)
        }
        return failure ?: seal(spec, content, staging, job, origin(spec, pinned, from))
    }

    private fun origin(spec: ResourceSpec, pinned: Boolean, from: Incoming): String = when {
        spec.url != null && (pinned || from == Incoming.FROM_SERVER_OFFICIAL) -> DOWNLOADABLE
        from == Incoming.FROM_PERSON -> IMPORTED
        else -> RESTORED
    }

    private fun seal(spec: ResourceSpec, content: File, staging: File, job: Job, origin: String): InstallResult {
        if (!spec.requiredFiles.all { File(content, it).isFile }) return InstallResult.INVALID
        if (!spec.check(File(content, spec.requiredFiles.first()))) return InstallResult.INVALID
        val files = content.listFiles().orEmpty().filter { it.isFile }
        val installed = contentId(files.associate { it.name to digest(it.inputStream(), job::stopIfCancelled) })
        return synchronized(commit) {
            if (job.cancellation.cancelled) {
                InstallResult.CANCELLED
            } else {
                switchTo(spec, content, staging, installed, origin)
            }
        }
    }

    private fun switchTo(
        spec: ResourceSpec,
        content: File,
        staging: File,
        installed: String,
        origin: String
    ): InstallResult {
        val home = directory(spec.id)
        val generation = File(home, "$GENERATION${System.nanoTime()}")
        Files.move(content.toPath(), generation.toPath())
        val record = File(staging, CURRENT)
        record.writeText(recordOf(generation.name, spec.version, installed, origin))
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
