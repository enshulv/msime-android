/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.resources

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FilterInputStream
import java.io.InputStream
import java.security.MessageDigest
import java.util.concurrent.Executor
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

private const val ID = "model"
private const val ROOMY = 1L shl 20

private class Probed<T>(private val items: List<T>) : AbstractList<T>() {
    var onLookup: () -> Unit = {}
    var lookups = 0

    override val size get() = items.size

    override fun get(index: Int): T {
        if (index == 0) look()
        return items[index]
    }

    override fun contains(element: T): Boolean {
        look()
        return items.indexOf(element) >= 0
    }

    private fun look() {
        lookups++
        onLookup()
    }
}

class UnpackCancelTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val direct = Executor { it.run() }
    private val root by lazy { File(folder.root, "resources") }
    private val wanted = listOf("encoder.int8.onnx", "tokens.txt")

    private fun spec(
        archive: ByteArray,
        unpack: Unpack,
        version: String = "1",
        rule: ImportRule = ImportRule.MATCHES_DIGEST
    ) = ResourceSpec(
        ID,
        0,
        0,
        version,
        "https://example.invalid/model.pack",
        archive.size.toLong(),
        MessageDigest.getInstance("SHA-256").digest(archive).joinToString("") { "%02x".format(it) },
        0,
        0,
        unpack,
        rule
    )

    private fun tar(names: List<String> = wanted, version: String = "1") =
        spec(Bz2Fixtures.USTAR, Unpack.TarBz2(names, ROOMY), version)

    private fun store(spec: ResourceSpec, served: ByteArray = Bz2Fixtures.USTAR) = OptionalResources(
        root,
        listOf(spec),
        { _, target, _, progress ->
            target.writeBytes(served)
            progress(served.size.toLong())
            FetchResult.DONE
        },
        { false },
        direct,
        direct,
        { Long.MAX_VALUE }
    )

    private fun OptionalResources.fetch(): InstallResult {
        var result: InstallResult? = null
        download(ID, false) { result = it }
        return result!!
    }

    private fun tree() = root.walkTopDown().filter { it != root }.map { it.relativeTo(root).path }.toSet()

    private fun zip(vararg entries: Pair<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { stream ->
            for ((name, content) in entries) {
                stream.putNextEntry(ZipEntry(name))
                stream.write(content)
            }
        }
        return out.toByteArray()
    }

    @Test
    fun cancellingWhileUnpackingStopsThereAndKeepsTheOldCopy() {
        store(tar()).fetch()
        val before = tree()
        val names = Probed(wanted)
        val store = store(tar(names, "2"))
        var told = 0
        store.observe(ID) { told++ }
        names.lookups = 0
        names.onLookup = { store.cancel(ID) }

        assertEquals(InstallResult.CANCELLED, store.fetch())

        assertEquals(1, names.lookups)
        assertEquals(before, tree())
        assertEquals("1", store.ready(ID)!!.version)
        assertEquals(0, told)
        names.onLookup = {}
        assertEquals(InstallResult.INSTALLED, store.fetch())
        assertEquals("2", store.ready(ID)!!.version)
    }

    @Test
    fun cancellingWhileUnzippingStopsAndLeavesNothing() {
        val archive = zip("pack/a.model" to ByteArray(512 * 1024) { it.toByte() })
        val members = Probed(listOf(ZipMember(".model", "model", true)))
        val store = store(spec(archive, Unpack.Zip(members)), archive)
        members.onLookup = { store.cancel(ID) }

        assertEquals(InstallResult.CANCELLED, store.fetch())

        assertNull(store.ready(ID))
        assertEquals(emptyList<File>(), root.walkTopDown().filter { it.isFile }.toList())
    }

    @Test
    fun cancellingAnImportStopsReadingTheSource() {
        val source = ByteArray(1024 * 1024)
        val store = store(spec(source, Unpack.Single("words.dat")))
        var reads = 0
        val input = object : FilterInputStream(source.inputStream()) {
            override fun read(into: ByteArray, offset: Int, length: Int): Int {
                reads++
                store.cancel(ID)
                return super.read(into, offset, minOf(length, 1024))
            }
        }

        assertEquals(InstallResult.CANCELLED, store.import(ID, input as InputStream))

        assertEquals(1, reads)
        assertEquals(emptyList<File>(), root.walkTopDown().filter { it.isFile }.toList())
        assertEquals(InstallResult.INSTALLED, store.import(ID, source.inputStream()))
    }

    @Test
    fun unpackingIsItsOwnStateAndItsProgressMoves() {
        val names = Probed(wanted)
        val store = store(tar(names))
        val seen = mutableListOf<ResourceState>()
        names.lookups = 0
        names.onLookup = { seen.add(store.state(ID)) }

        store.fetch()
        names.onLookup = {}

        val total = 2L * Bz2Fixtures.USTAR.size
        assertTrue(seen.toString(), seen.isNotEmpty())
        for (state in seen) {
            assertTrue(seen.toString(), state is ResourceState.Unpacking)
            state as ResourceState.Unpacking
            assertEquals(total, state.total)
            assertTrue(seen.toString(), state.done > total / 2 && state.done <= total)
        }
        assertTrue(store.state(ID) is ResourceState.Installed)
    }

    @Test
    fun aNewStoreClearsWhatAKilledUnpackLeft() {
        val half = File(root, "$ID/staging-1/content/encoder.int8.onnx")
        half.parentFile!!.mkdirs()
        half.writeText("half")
        val orphan = File(root, "$ID/g1/tokens.txt")
        orphan.parentFile!!.mkdirs()
        orphan.writeText("orphan")

        val store = store(tar())

        assertEquals(ResourceState.Absent, store.state(ID))
        assertEquals(emptyList<File>(), root.walkTopDown().filter { it.isFile }.toList())
        assertTrue(!File(root, "$ID/staging-1").exists())
        assertTrue(!File(root, "$ID/g1").exists())
    }

    @Test
    fun aNewStoreKeepsTheInstalledCopyWhileClearingLeftovers() {
        store(tar()).fetch()
        val installed = tree()
        val half = File(root, "$ID/staging-1/incoming")
        half.parentFile!!.mkdirs()
        half.writeText("half")

        val store = store(tar(version = "2"))

        assertEquals("1", store.ready(ID)!!.version)
        assertEquals(installed, tree())
    }
}
