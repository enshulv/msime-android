package app.msime.android.data.backup

import app.msime.android.core.MsimeEngine
import app.msime.android.credentials.CredentialStore
import app.msime.android.data.DictionaryRepository
import app.msime.android.data.FileImport
import app.msime.android.data.WordKind
import app.msime.android.services.SecretBindings
import app.msime.android.services.sync.PlainCipher
import app.msime.android.services.sync.scratch
import app.msime.android.services.sync.write
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.SettingsTransfer
import app.msime.android.testing.FakeContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.Executor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private val WEIGHTS = listOf(2147483647L, 10L, 0L, -1L, -2L, -100000L, -2147483648L)

private val OLD_FILE = WEIGHTS.mapIndexed { index, weight -> "cyy\t第${index}条\t$weight\n" }.joinToString("")

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PhraseWeightRoundTripTest {
    private class Device(keepsUserData: Boolean = true) {
        private val directory = scratch()
        private val context = FakeContext()

        private fun open() = MsimeEngine().also {
            it.init("/absent/pinyin.dict", "/absent/english.dict", directory.absolutePath)
        }

        val dictionaries = DictionaryBackup(::open, { 0 }, Executor { it.run() })

        val repository = BackupRepository(
            SettingsTransfer(SettingsStore(context), { it() }, emptyList()),
            BackupLocations(scratch(), scratch().resolve("models"), scratch()),
            SecretBindings(CredentialStore(scratch(), PlainCipher), SettingsStore(context)),
            if (keepsUserData) UserDataBackup(directory, Executor { it.run() }) else null,
            null,
            dictionaries
        )

        fun <T> words(action: (DictionaryRepository) -> T): T = open().use { action(DictionaryRepository(it)) }

        fun import(content: String): FileImport = words { it.import(WordKind.PHRASE, content, false) }

        fun phrases(): String = words { it.export(WordKind.PHRASE) }

        fun archive(): File {
            val bytes = ByteArrayOutputStream()
            assertNotNull(repository.export(bytes, false))
            return scratch().resolve("out.zip").also { it.writeBytes(bytes.toByteArray()) }
        }
    }

    private fun filled(keepsUserData: Boolean = true) = Device(keepsUserData).also {
        assertEquals(WEIGHTS.size, it.import(OLD_FILE).imported)
    }

    private fun weightsOf(content: String): List<Long> =
        content.lines().filter { it.isNotEmpty() }.map { it.substringAfterLast('\t').toLong() }

    private fun restored(source: Device, mode: RestoreMode): Device {
        val target = Device()
        val result = target.repository.restore(source.archive(), mode)
        assertEquals(emptyList<RestoreStep>(), (result as Restore.Done).failed)
        return target
    }

    @Test
    fun aFileAlreadyExportedWithNegativeWeightsIsImported() {
        val device = Device()
        val result = device.import("\uFEFF$OLD_FILE")
        assertEquals(WEIGHTS.size, result.imported)
        assertEquals(0, result.failures.size)
        assertEquals(WEIGHTS, weightsOf(device.phrases()))
    }

    @Test
    fun theExportedPhraseFileImportsBackUnchanged() {
        val exported = filled().phrases()
        val second = Device()
        assertEquals(0, second.import(exported).failures.size)
        assertEquals(exported, second.phrases())
    }

    @Test
    fun anUnusableWeightCostsOnlyItsOwnLine() {
        val device = Device()
        val result = device.import("a\t甲\t-1\nb\t乙\t-2147483649\nc\t丙\t2147483648\nd\t丁\t-x\ne\t戊\t0\n")
        assertEquals(2, result.imported)
        assertEquals(listOf(2, 3, 4), result.failures.map { it.line })
        assertEquals(listOf(-1L, 0L), weightsOf(device.phrases()))
    }

    @Test
    fun theDictionaryFilesOfABackupImportUnchanged() {
        val source = filled()
        val target = Device()
        assertEquals(DictionaryImport.DONE, target.repository.importDictionaries(source.archive()))
        assertEquals(source.phrases(), target.phrases())
    }

    @Test
    fun aBackupWithoutASnapshotRestoresThePhrasesFromTheirFile() {
        val source = filled(keepsUserData = false)
        assertEquals(source.phrases(), restored(source, RestoreMode.FILE).phrases())
    }

    @Test
    fun restoringABackupKeepsEveryWeight() {
        val source = filled()
        assertEquals(source.phrases(), restored(source, RestoreMode.FILE).phrases())
    }

    @Test
    fun restoringFromASyncedDeviceKeepsEveryWeight() {
        val source = filled()
        assertEquals(source.phrases(), restored(source, RestoreMode.SYNC).phrases())
    }
}
