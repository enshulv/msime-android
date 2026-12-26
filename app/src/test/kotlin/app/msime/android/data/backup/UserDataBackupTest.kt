package app.msime.android.data.backup

import app.msime.android.core.MsimeEngine
import app.msime.android.engine.useUserData
import app.msime.android.services.sync.scratch
import java.io.File
import java.util.concurrent.Executor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UserDataBackupTest {
    private class Store {
        val directory = scratch()
        val port = UserDataBackup(directory, Executor { it.run() })

        fun add(code: String, text: String) = engine { it.addQuickPhrase(code, text) }

        fun phrases(): List<String> = engine { it.quickPhrases().toList() }

        private fun <T> engine(action: (MsimeEngine) -> T): T = MsimeEngine().use {
            check(it.useUserData(directory.absolutePath))
            action(it)
        }
    }

    private fun exported(store: Store): File = scratch().also { assertTrue(store.port.export(it)) }

    private fun File.mergedInto(store: Store) = store.port.merge(resolve("snapshot.tsv"), resolve("seeds"))

    @Test
    fun whatOneDeviceExportsAnotherMergesIn() {
        val first = Store()
        first.add("dz", "海淀区")
        val second = Store()
        second.add("sj", "手机号")
        assertTrue(exported(first).mergedInto(second))
        assertEquals(2, second.phrases().size)
        assertTrue(second.phrases().any { "海淀区" in it })
    }

    @Test
    fun anEmptyStoreExportsASnapshotThatChangesNothing() {
        val target = Store()
        target.add("dz", "海淀区")
        val before = target.phrases()
        assertTrue(exported(Store()).mergedInto(target))
        assertEquals(before, target.phrases())
    }

    @Test
    fun clearingRemovesWhatWasStored() {
        val store = Store()
        store.add("dz", "海淀区")
        assertTrue(store.port.clear())
        assertEquals(emptyList<String>(), store.phrases())
    }

    @Test
    fun anUnreadableSnapshotIsRefusedAndKeepsTheData() {
        val store = Store()
        store.add("dz", "海淀区")
        val before = store.phrases()
        val broken = scratch()
        broken.resolve("snapshot.tsv").writeText("not a snapshot")
        assertFalse(broken.mergedInto(store))
        assertFalse(scratch().mergedInto(store))
        assertEquals(before, store.phrases())
    }

    @Test
    fun theExportHoldsOnlyWhatTheArchiveAccepts() {
        val store = Store()
        store.add("dz", "海淀区")
        val staging = exported(store)
        val names = staging.walk().filter { it.isFile }.map { it.relativeTo(staging).invariantSeparatorsPath }.toList()
        assertTrue(names.toString(), "snapshot.tsv" in names)
        assertTrue(names.toString(), names.all { it == "snapshot.tsv" || it.startsWith("seeds/") })
    }
}
