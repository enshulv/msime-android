package app.msime.android.resources

import app.msime.android.services.voice.local.LocalAsrModel
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.Executor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

private const val ID = "model"
private const val ROOMY = 1L shl 20

class LocalModelResourcesTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val direct = Executor { it.run() }
    private var space = Long.MAX_VALUE
    private val root by lazy { File(folder.root, "resources") }

    private fun spec(archive: ByteArray, files: List<String>, limit: Long = ROOMY) = ResourceSpec(
        ID,
        0,
        0,
        "1",
        "https://example.invalid/model.tar.bz2",
        archive.size.toLong(),
        MessageDigest.getInstance("SHA-256").digest(archive).joinToString("") { "%02x".format(it) },
        0,
        0,
        Unpack.TarBz2(files, limit)
    )

    private fun install(archive: ByteArray, spec: ResourceSpec): Pair<OptionalResources, InstallResult> {
        val store = OptionalResources(
            root,
            listOf(spec),
            { _, target, _, progress ->
                target.writeBytes(archive)
                progress(archive.size.toLong())
                FetchResult.DONE
            },
            { false },
            direct,
            direct,
            { space }
        )
        var result: InstallResult? = null
        store.download(ID, false) { result = it }
        return store to result!!
    }

    private fun leftovers() = root.walkTopDown().filter { it.isFile }.count()

    private val wanted = listOf("encoder.int8.onnx", "tokens.txt")

    @Test
    fun aPackageInstallsItsListedFilesUnderTheirNames() {
        val (store, result) = install(Bz2Fixtures.USTAR, spec(Bz2Fixtures.USTAR, wanted))

        assertEquals(InstallResult.INSTALLED, result)
        assertEquals("a 0\nb 1\n", store.ready(ID)!!.file("tokens.txt").readText())
        assertEquals(1280L, store.ready(ID)!!.file("encoder.int8.onnx").length())
    }

    @Test
    fun anImportedPackageInstallsTheSameWay() {
        val (store, _) = install(Bz2Fixtures.USTAR, spec(Bz2Fixtures.USTAR, wanted))
        store.delete(ID)

        assertEquals(InstallResult.INSTALLED, store.import(ID, Bz2Fixtures.USTAR.inputStream()))
    }

    @Test
    fun aPackageLackingAFileIsNotInstalled() {
        val (store, result) = install(Bz2Fixtures.USTAR, spec(Bz2Fixtures.USTAR, wanted + "joiner.onnx"))

        assertEquals(InstallResult.INVALID, result)
        assertNull(store.ready(ID))
        assertEquals(0, leftovers())
    }

    @Test
    fun aPackageThatUnpacksPastItsLimitIsNotInstalled() {
        val (_, result) = install(Bz2Fixtures.USTAR, spec(Bz2Fixtures.USTAR, wanted, limit = 1279))

        assertEquals(InstallResult.TOO_LARGE, result)
        assertEquals(0, leftovers())
    }

    @Test
    fun aDamagedPackageIsNotInstalled() {
        val cut = Bz2Fixtures.USTAR.copyOf(Bz2Fixtures.USTAR.size / 2)

        val (_, result) = install(cut, spec(cut, wanted))

        assertEquals(InstallResult.INVALID, result)
        assertEquals(0, leftovers())
    }

    @Test
    fun roomIsNeededForTheArchiveAndWhatComesOutOfIt() {
        val spec = spec(Bz2Fixtures.USTAR, wanted)
        space = spec.bytes + ROOMY - 1

        assertEquals(InstallResult.NO_SPACE, install(Bz2Fixtures.USTAR, spec).second)
    }

    @Test
    fun everyLocalModelIsInTheCatalogWithTheFilesItLoads() {
        for (model in LocalAsrModel.values()) {
            val entry = resourceCatalog.single { it.id == model.id }

            assertEquals(model.files, entry.requiredFiles)
        }
    }

    @Test
    fun theSpeechDetectorIsInTheCatalog() {
        val entry = resourceCatalog.single { it.id == SPEECH_DETECTOR }

        assertEquals(listOf(SPEECH_DETECTOR_FILE), entry.requiredFiles)
    }
}
