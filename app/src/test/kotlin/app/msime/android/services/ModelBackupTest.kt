package app.msime.android.services

import app.msime.android.data.backup.BackupLocations
import app.msime.android.data.backup.BackupRepository
import app.msime.android.data.backup.ModelCounts
import app.msime.android.data.backup.Restore
import app.msime.android.data.backup.RestoreMode
import app.msime.android.data.backup.RestoreStep
import app.msime.android.data.backup.SecretsPort
import app.msime.android.data.backup.Written
import app.msime.android.data.backup.put
import app.msime.android.data.backup.scratch
import app.msime.android.data.backup.zip
import app.msime.android.resources.FetchResult
import app.msime.android.resources.ImportRule
import app.msime.android.resources.OptionalResources
import app.msime.android.resources.ResourceFetcher
import app.msime.android.resources.ResourceSpec
import app.msime.android.resources.ResourceState
import app.msime.android.resources.Unpack
import app.msime.android.resources.ZipMember
import app.msime.android.resources.resourceCatalog
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.SettingsTransfer
import app.msime.android.testing.FakeContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.Executor
import java.util.zip.ZipFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val MODEL = "language-model"
private const val OTHER = "english-phrases"
private const val SPEECH = "speech"
private const val HANDWRITING = "handwriting"

internal class Models {
    private val direct = Executor { it.run() }

    private fun spec(
        id: String,
        content: String,
        unpack: Unpack,
        importRule: ImportRule = ImportRule.MATCHES_DIGEST,
        url: String? = "https://example.invalid/$id",
        check: (File) -> Boolean = { true }
    ) = ResourceSpec(
        id, 0, 0, "1", url, content.toByteArray().size.toLong(), digest(content), 0, 0,
        unpack, importRule, check
    )

    val language = "language words ".repeat(100)
    val phrases = "phrases"

    val catalog = listOf(
        spec(MODEL, language, Unpack.Single("sc.lm")),
        spec(OTHER, phrases, Unpack.Single("phrases.msd")),
        spec(
            SPEECH,
            "archive",
            Unpack.TarBz2(
                listOf("model.onnx", "tokens.txt"),
                1L shl 20,
                mapOf("model.onnx" to digest("weights"), "tokens.txt" to digest("tokens"))
            )
        ),
        spec(
            HANDWRITING,
            "archive",
            Unpack.Zip(listOf(ZipMember(".model", "model", true), ZipMember("COPYING", "COPYING", false))),
            ImportRule.PASSES_CHECK
        ) { it.readText().startsWith("strokes") }
    )

    fun importOnly(id: String, content: String) = spec(id, content, Unpack.Single("$id.msd"), url = null)

    fun store(root: File = scratch(), listed: List<ResourceSpec> = catalog) = OptionalResources(
        root,
        listed,
        ResourceFetcher { _, _, _, _ -> FetchResult.FAILED },
        { false },
        direct,
        direct
    )

    fun full() = store().apply {
        place(MODEL, "sc.lm" to language)
        place(OTHER, "phrases.msd" to phrases)
        place(SPEECH, "model.onnx" to "weights", "tokens.txt" to "tokens")
        place(HANDWRITING, "model" to "strokes of mine", "COPYING" to "licence")
    }

    private fun digest(text: String) =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
}

internal fun OptionalResources.place(id: String, vararg files: Pair<String, String>) {
    val source = scratch()
    for ((name, text) in files) source.put(name, text)
    installUnpacked(id, source)
}

internal fun OptionalResources.text(id: String, name: String) = ready(id)?.file(name)?.readText()

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ModelBackupTest {
    private val models = Models()

    private fun digest(text: String) =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

    private fun repository(resources: OptionalResources, files: File = scratch()) = BackupRepository(
        SettingsTransfer(SettingsStore(FakeContext()), { it() }, emptyList()),
        BackupLocations(files, scratch()),
        SecretsPort { emptyList() },
        null,
        null,
        null,
        models = ModelBackup(resources)
    )

    @Test
    fun aBackupOrASnapshotNeverCarriesAModel() {
        val bytes = ByteArrayOutputStream()
        val repository = repository(models.full())
        val snapshot = scratch().resolve("s.zip")

        assertEquals(Written(), repository.write(snapshot, includeSkins = true))
        assertEquals(Written(), repository.export(bytes))

        for (archive in listOf(snapshot, scratch().resolve("e.zip").apply { writeBytes(bytes.toByteArray()) })) {
            val names = ZipFile(archive).use { zip -> zip.entries().toList().map { it.name } }
            assertTrue("$names", "settings.json" in names && names.none { it.startsWith("models/") })
        }
    }

    @Test
    fun aDamagedFileInAnOlderBackupIsNotInstalledAndEverythingElseIsRestored() {
        val files = scratch()
        val archive = zip(
            mapOf(
                "settings.json" to "{}",
                "custom_translations.txt" to "kept",
                "models/$MODEL/sc.lm" to "rotten",
                "models/$OTHER/phrases.msd" to models.phrases,
                "models/$SPEECH/model.onnx" to "weights",
                "models/$SPEECH/tokens.txt" to "tampered",
                "models/$HANDWRITING/model" to "not a model"
            )
        )
        val empty = models.store()

        val done = repository(empty, files).restore(archive, RestoreMode.FILE) as Restore.Done

        assertEquals(ModelCounts(failed = 3), done.models)
        assertEquals(emptyList<RestoreStep>(), done.failed)
        assertEquals("kept", files.resolve("custom_translations.txt").readText())
        assertEquals(models.phrases, empty.text(OTHER, "phrases.msd"))
        for (id in listOf(MODEL, SPEECH, HANDWRITING)) assertEquals(ResourceState.Absent, empty.state(id))
    }

    @Test
    fun unknownResourcesAreCountedAndNothingIsWrittenToThePlainModelDirectory() {
        val files = scratch()
        val archive = zip(
            mapOf(
                "settings.json" to "{}",
                "models/from-a-newer-version/weights" to "x",
                "models/m.bin" to "model"
            )
        )

        val done = repository(models.store(), files).restore(archive, RestoreMode.FILE) as Restore.Done

        assertEquals(ModelCounts(unknown = 2), done.models)
        assertTrue(!files.resolve("models").exists())
    }

    @Test
    fun aLooseModelFromAnOlderBackupIsInstalledWhenItsNameAndDigestAreKnown() {
        val archive = zip(mapOf("settings.json" to "{}", "models/sc.lm" to models.language))
        val empty = models.store()

        val done = repository(empty).restore(archive, RestoreMode.SYNC) as Restore.Done

        assertEquals(ModelCounts(), done.models)
        assertEquals(models.language, empty.text(MODEL, "sc.lm"))
    }

    @Test
    fun whatIsAlreadyInstalledIsNotReplacedByWhatABackupHolds() {
        val archive = zip(mapOf("settings.json" to "{}", "models/$HANDWRITING/model" to "strokes from the backup"))
        val phone = models.store().apply { place(HANDWRITING, "model" to "strokes of this phone") }

        for (mode in RestoreMode.entries) {
            assertEquals(ModelCounts(), (repository(phone).restore(archive, mode) as Restore.Done).models)
        }

        assertEquals("strokes of this phone", phone.text(HANDWRITING, "model"))
    }

    @Test
    fun theFilesOfEveryArchivedResourceArePinnedToTheArchiveTheyCameFrom() {
        val pinned = resourceCatalog.mapNotNull { spec ->
            (spec.unpack as? Unpack.TarBz2)?.let { layout ->
                spec.sha256.take(8) to digest(layout.fileNames.joinToString("") { layout.digests.getValue(it) })
            }
        }.toMap()

        assertEquals(
            mapOf(
                "fa5f63d6" to "0384dcf849e2bf75a26764fa2055dc100dae146d713575469f4809fe96ad1ebe",
                "5d02c36d" to "a43c895999de44cbb36db6c44cecc510d39ed35f9f431f02092725c078369ead",
                "7d1efa21" to "71e59eda25061e81f581c76cc165033e375a2e511d04e40e768e2bf09a5b74dc"
            ),
            pinned
        )
    }
}
