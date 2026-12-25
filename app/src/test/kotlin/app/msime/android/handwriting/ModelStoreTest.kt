package app.msime.android.handwriting

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ModelStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val language = HandwritingLanguage.SIMPLIFIED
    private val good = "MODEL good".toByteArray()

    private fun archive(model: ByteArray?, name: String = "pack/handwriting-zh_CN.model"): ByteArray {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            zip.putNextEntry(entry("pack/COPYING"))
            zip.write("LICENSE TEXT".toByteArray())
            if (model != null) {
                zip.putNextEntry(entry(name))
                zip.write(model)
            }
        }
        return bytes.toByteArray()
    }

    private fun entry(name: String) = ZipEntry(name).apply { time = 1_600_000_000_000 }

    private fun sha256(bytes: ByteArray) =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun offer(bytes: ByteArray) = ModelDownload(
        "https://models.example/pack.zip",
        sha256(bytes),
        bytes.size.toLong(),
        "Tegaki",
        "LGPL-2.1"
    )

    private val directory by lazy { File(folder.root, "handwriting") }

    private fun store(download: ModelDownload = offer(archive(good))) = ModelStore(
        directory,
        validate = { it.readText().startsWith("MODEL") },
        catalog = mapOf(language to download)
    )

    private fun serving(bytes: ByteArray) = ModelFetcher { _, target, received ->
        target.writeBytes(bytes)
        received(bytes.size.toLong())
        true
    }

    private fun files() = directory.list()?.sorted() ?: emptyList()

    @Test
    fun aVerifiedDownloadInstallsTheModelAndItsLicence() {
        val store = store()
        assertTrue(store.download(language, serving(archive(good))))
        assertEquals("MODEL good", store.installed(language)!!.readText())
        assertEquals(good.size.toLong(), store.sizeBytes(language))
        assertEquals("LICENSE TEXT", store.licence(language))
        assertEquals(2, files().size)
    }

    @Test
    fun aDownloadWithTheWrongDigestLeavesNothingBehind() {
        val store = store()
        assertFalse(store.download(language, serving(archive("MODEL other".toByteArray()))))
        assertNull(store.installed(language))
        assertEquals(emptyList<String>(), files())
    }

    @Test
    fun aBrokenTransferLeavesNoHalfFile() {
        val failures = listOf(
            ModelFetcher { _, target, _ ->
                target.writeText("half")
                false
            },
            ModelFetcher { _, target, _ ->
                target.writeText("half")
                throw IOException()
            }
        )
        for (fetcher in failures) {
            val store = store()
            assertFalse(store.download(language, fetcher))
            assertEquals(emptyList<String>(), files())
            assertNull(store.progress(language))
        }
    }

    @Test
    fun anArchiveWithoutAUsableModelIsNotInstalled() {
        for (bytes in listOf(archive(null), archive("junk".toByteArray()), "not a zip".toByteArray())) {
            val store = store(offer(bytes))
            assertFalse(store.download(language, serving(bytes)))
            assertEquals(emptyList<String>(), files())
        }
    }

    @Test
    fun progressIsVisibleWhileDownloadingAndASecondDownloadIsRefused() {
        val bytes = archive(good)
        val store = store()
        var during: Float? = null
        var second = true
        store.download(language) { _, target, received ->
            received(bytes.size / 2L)
            during = store.progress(language)
            second = store.download(language, serving(bytes))
            target.writeBytes(bytes)
            true
        }
        assertEquals((bytes.size / 2L).toFloat() / bytes.size, during!!, 0.001f)
        assertFalse(second)
        assertNull(store.progress(language))
    }

    @Test
    fun aModelFileOrTheArchiveCanBeImported() {
        for (bytes in listOf(good, archive(good))) {
            val store = store()
            assertTrue(store.import(language, bytes.inputStream()))
            assertEquals("MODEL good", store.installed(language)!!.readText())
        }
    }

    @Test
    fun aRejectedImportKeepsTheModelAlreadyThere() {
        val store = store()
        store.import(language, good.inputStream())
        assertFalse(store.import(language, "junk".toByteArray().inputStream()))
        val failing = object : InputStream() {
            override fun read(): Int = throw IOException()
        }
        assertFalse(store.import(language, failing))
        assertEquals("MODEL good", store.installed(language)!!.readText())
        assertEquals(1, files().size)
    }

    @Test
    fun anImportLargerThanAnyModelIsStopped() {
        val store = ModelStore(directory, validate = { true }, catalog = emptyMap(), sizeLimit = 200)
        assertFalse(store.import(language, ByteArray(201).inputStream()))
        assertTrue(store.import(language, ByteArray(200).inputStream()))
        assertFalse(store.import(language, archive(ByteArray(201)).inputStream()))
    }

    @Test
    fun deletingRemovesTheModelAndItsLicence() {
        val store = store()
        store.download(language, serving(archive(good)))
        store.delete(language)
        assertNull(store.installed(language))
        assertEquals(0L, store.sizeBytes(language))
        assertEquals(emptyList<String>(), files())
    }

    @Test
    fun thePublishedModelsArePinnedByDigest() {
        assertEquals(listOf(HandwritingLanguage.SIMPLIFIED), publishedModels.keys.toList())
        for (model in publishedModels.values) {
            assertTrue(model.url.startsWith("https://github.com/tegaki/tegaki/releases/download/v0.3/"))
            assertEquals(64, model.sha256.length)
            assertEquals("LGPL-2.1", model.license)
        }
    }
}
