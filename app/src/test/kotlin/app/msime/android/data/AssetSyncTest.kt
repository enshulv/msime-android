package app.msime.android.data

import java.io.File
import java.io.IOException
import java.io.InputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AssetSyncTest {
    @get:Rule
    val temporary = TemporaryFolder()

    private val assets = mutableMapOf(
        "dict/pinyin.msd" to "pinyin one",
        "dict/english.msd" to "english one",
        "helpcode/xiaohe.txt" to "codes one"
    )
    private val opened = mutableListOf<String>()
    private var broken: String? = null

    private val sync = AssetSync(
        list = { folder -> assets.keys.filter { it.startsWith("$folder/") }.map { it.substringAfter('/') } },
        open = { path ->
            opened += path
            if (path == broken) failingStream() else assets.getValue(path).byteInputStream()
        }
    )

    private fun failingStream(): InputStream = object : InputStream() {
        private var served = 0
        override fun read(): Int = if (served++ < 3) 'x'.code else throw IOException("disk full")
    }

    private fun install(stamp: String) = sync.install(temporary.root, stamp)

    private fun read(path: String) = File(temporary.root, path).readText()

    private fun names(folder: String) = File(temporary.root, folder).list().orEmpty().sorted()

    @Test
    fun freshInstallCopiesEveryAsset() {
        assertTrue(install("1"))
        assertEquals("pinyin one", read("dict/pinyin.msd"))
        assertEquals("english one", read("dict/english.msd"))
        assertEquals("codes one", read("helpcode/xiaohe.txt"))
    }

    @Test
    fun sameStampCopiesNothingAgain() {
        install("1")
        opened.clear()
        assertTrue(install("1"))
        assertEquals(emptyList<String>(), opened)
    }

    @Test
    fun missingFileIsRestoredUnderTheSameStamp() {
        install("1")
        File(temporary.root, "dict/pinyin.msd").delete()
        assertTrue(install("1"))
        assertEquals("pinyin one", read("dict/pinyin.msd"))
    }

    @Test
    fun upgradeReplacesContentAndRemovesDictionariesNoLongerShipped() {
        temporary.newFolder("dict")
        File(temporary.root, "dict/pinyin.dict").writeText("old format")
        File(temporary.root, "dict/.version").writeText("0")
        File(temporary.root, "user_dict.tsv").writeText("mine")
        temporary.newFolder("helpcode")
        File(temporary.root, "helpcode/own.txt").writeText("kept")

        assertTrue(install("1"))

        assertEquals(listOf(".version", "english.msd", "pinyin.msd"), names("dict"))
        assertEquals("mine", read("user_dict.tsv"))
        assertEquals("kept", read("helpcode/own.txt"))
    }

    @Test
    fun interruptedInstallLeavesNoStampAndTheNextRunFinishesIt() {
        install("1")
        assets["dict/pinyin.msd"] = "pinyin two"
        assets["dict/english.msd"] = "english two"
        broken = "dict/english.msd"

        assertFalse(install("2"))
        assertFalse(File(temporary.root, "dict/.version").exists())
        assertEquals("english one", read("dict/english.msd"))

        broken = null
        assertTrue(install("2"))
        assertEquals("english two", read("dict/english.msd"))
        assertEquals("pinyin two", read("dict/pinyin.msd"))
        assertEquals(listOf(".version", "english.msd", "pinyin.msd"), names("dict"))
    }

    @Test
    fun goingBackToTheEarlierStampAfterAFailedUpgradeReinstalls() {
        install("1")
        broken = "dict/english.msd"
        install("2")
        broken = null
        opened.clear()
        assertTrue(install("1"))
        assertTrue(opened.isNotEmpty())
    }
}
