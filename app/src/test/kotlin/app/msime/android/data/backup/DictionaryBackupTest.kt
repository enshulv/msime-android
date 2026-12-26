package app.msime.android.data.backup

import app.msime.android.core.MsimeEngine
import app.msime.android.data.DictionaryRepository
import app.msime.android.data.WordKind
import app.msime.android.services.sync.scratch
import app.msime.android.services.sync.write
import java.io.File
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DictionaryBackupTest {
    private class Store(var wubiVersion: Int = 0, engineThread: Executor = Executor { it.run() }) {
        private val directory = scratch()
        var openedOn: Thread? = null

        private fun open() = MsimeEngine().also {
            openedOn = Thread.currentThread()
            it.init("/absent/pinyin.dict", "/absent/english.dict", directory.absolutePath)
        }

        val port = DictionaryBackup(::open, { wubiVersion }, engineThread)

        fun <T> words(action: (DictionaryRepository) -> T): T = open().use { action(DictionaryRepository(it)) }

        fun exported(): Map<String, String> {
            val target = scratch()
            check(port.export(target))
            return target.listFiles().orEmpty().associate { it.name to it.readText() }
        }
    }

    private fun files(entries: Map<String, String>): List<File> {
        val directory = scratch()
        return entries.map { (name, text) -> directory.write(name, text) }
    }

    @Test
    fun nothingAddedExportsNoFiles() {
        assertEquals(emptyMap<String, String>(), Store().exported())
    }

    @Test
    fun wordsAndPhrasesExportedByOneDeviceImportIntoAnother() {
        val first = Store()
        first.words { it.import(WordKind.PINYIN, "测试词\tce'shi'ci\t5", false) }
        first.words { it.import(WordKind.PHRASE, "dz\t海淀区", false) }
        val exported = first.exported()
        assertEquals(setOf("quanpin.txt", "quick.txt"), exported.keys)
        assertEquals(true, exported.values.all { it.startsWith("\uFEFF") })

        val second = Store()
        assertEquals(DictionaryImport.DONE, second.port.import(files(exported)))
        assertEquals(exported, second.exported())
    }

    @Test
    fun aRejectedLineIsReportedAndTheOthersAreKept() {
        val store = Store()
        val result = store.port.import(files(mapOf("quanpin.txt" to "测试词\tce'shi'ci\t5\n没有读音的一行")))
        assertEquals(DictionaryImport.PARTIAL, result)
        assertEquals(setOf("quanpin.txt"), store.exported().keys)
    }

    @Test
    fun theWubiFileBelongsToTheChosenVersion() {
        val store = Store(wubiVersion = 1)
        assertEquals(DictionaryImport.DONE, store.port.import(files(mapOf("wubi.txt" to "测试\timya\t1"))))
        assertEquals("", store.words { it.export(WordKind.WUBI86) })
        assertEquals(setOf("wubi.txt"), store.exported().keys)
        store.wubiVersion = 0
        assertEquals(emptySet<String>(), store.exported().keys)
    }

    @Test
    fun filesOfOtherNamesAreNotImported() {
        assertEquals(DictionaryImport.NO_DICTIONARY, Store().port.import(files(mapOf("other.txt" to "x"))))
    }

    @Test
    fun theEngineIsOnlyTouchedOnItsOwnThread() {
        val engineThread = Executors.newSingleThreadExecutor()
        try {
            val store = Store(engineThread = engineThread)
            store.exported()
            val expected = engineThread.submit<Thread> { Thread.currentThread() }.get()
            assertEquals(expected, store.openedOn)
        } finally {
            engineThread.shutdown()
        }
    }
}
