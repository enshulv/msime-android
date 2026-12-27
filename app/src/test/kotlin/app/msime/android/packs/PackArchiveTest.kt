package app.msime.android.packs

import java.io.File
import java.io.RandomAccessFile
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PackArchiveTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun extract(vararg items: ZipItem, fileName: String = "a.zip"): File {
        val archive = folder.newFile().writeZip(items.toList())
        val target = File(folder.newFolder(), "out")
        PackArchive.extract(archive, fileName, target)
        return target
    }

    private fun refused(problem: PackProblem, vararg items: ZipItem, fileName: String = "a.zip") {
        try {
            extract(*items, fileName = fileName)
            fail("accepted ${items.map { it.name }}")
        } catch (error: PackException) {
            assertEquals(error.message, problem, error.problem)
        }
    }

    private fun refusedFile(problem: PackProblem, archive: File) {
        try {
            PackArchive.extract(archive, "a.zip", File(folder.newFolder(), "out"))
            fail("accepted")
        } catch (error: PackException) {
            assertEquals(error.message, problem, error.problem)
        }
    }

    private fun names(target: File) = target.listFiles().orEmpty().map { it.name }.sorted()

    @Test
    fun flatAndFolderedArchivesGiveTheSameFiles() {
        val flat = extract(item("plugin.toml", "a"), ZipItem("table.txt", "b".toByteArray(), deflated = true))
        val foldered = extract(
            ZipItem("pack/"),
            item("pack/plugin.toml", "a"),
            item("pack/table.txt", "b"),
            item("__MACOSX/pack/x", "junk"),
            item("pack/.DS_Store", "junk")
        )
        assertEquals(listOf("plugin.toml", "table.txt"), names(flat))
        assertEquals(listOf("plugin.toml", "table.txt"), names(foldered))
        assertArrayEquals("b".toByteArray(), File(flat, "table.txt").readBytes())
    }

    @Test
    fun aBackslashSeparatesFolders() {
        assertEquals(listOf("plugin.toml"), names(extract(item("pack\\plugin.toml", "a"))))
    }

    @Test
    fun theExtensionIsZipInAnyCase() {
        assertEquals(listOf("plugin.toml"), names(extract(item("plugin.toml", "a"), fileName = "A.ZIP")))
        refused(PackProblem.NOT_ZIP, item("plugin.toml", "a"), fileName = "a.rar")
    }

    @Test
    fun anArchiveOverEightyMebibytesIsRefused() {
        val archive = folder.newFile()
        RandomAccessFile(archive, "rw").use { it.setLength(80L * 1024 * 1024 + 1) }
        refusedFile(PackProblem.ARCHIVE_TOO_LARGE, archive)
    }

    @Test
    fun damagedBytesAreRefused() {
        refusedFile(PackProblem.ARCHIVE_DAMAGED, folder.newFile().apply { writeText("not a zip at all, not close") })
    }

    @Test
    fun atMostSixtyFourEntries() {
        val items = (1..64).map { item("f$it.txt", "x") }
        assertEquals(64, names(extract(*items.toTypedArray())).size)
        refused(PackProblem.TOO_MANY_ENTRIES, *(items + item("g.txt", "x")).toTypedArray())
    }

    @Test
    fun declaredSizesAreLimitedPerFileAndInTotal() {
        val each = 16L * 1024 * 1024
        refused(PackProblem.FILE_TOO_LARGE, ZipItem("a.wav", deflated = true, declared = each + 1))
        refused(
            PackProblem.TOTAL_TOO_LARGE,
            *(1..5).map { ZipItem("$it.wav", deflated = true, declared = each) }.toTypedArray()
        )
    }

    @Test
    fun unsafeNamesAreRefused() {
        for (name in listOf("", "/etc/x", "\\x", "c:x", "../x", "a/../../x", "a\\..\\x", "..")) {
            refused(PackProblem.ENTRY_NAME, item(name, "x"))
        }
    }

    @Test
    fun linksAreRefusedEvenUnderAnIgnoredPath() {
        refused(PackProblem.SYMLINK, ZipItem("plugin.toml", "/etc/hosts".toByteArray(), mode = 0xA1ff))
        refused(PackProblem.SYMLINK, item("plugin.toml", "a"), ZipItem(".hidden", "x".toByteArray(), mode = 0xA1ff))
    }

    @Test
    fun aRepeatedNameIsRefused() {
        refused(PackProblem.DUPLICATE_ENTRY, item("plugin.toml", "a"), item("plugin.toml", "b"))
        refused(PackProblem.DUPLICATE_ENTRY, item("p/plugin.toml", "a"), item("p\\plugin.toml", "b"))
    }

    @Test
    fun contentThatDisagreesWithItsDeclaredSizeIsRefused() {
        val body = ByteArray(200) { 7 }
        refused(PackProblem.SIZE_MISMATCH, ZipItem("a.txt", body, deflated = true, declared = 100))
        refused(PackProblem.SIZE_MISMATCH, ZipItem("a.txt", body, deflated = true, declared = 300))
        refused(PackProblem.SIZE_MISMATCH, ZipItem("a.txt", body, declared = 100))
    }

    @Test
    fun contentThatFailsItsChecksumIsRefused() {
        val bytes = zipBytes(listOf(item("a.txt", "abcdef")))
        val at = String(bytes, Charsets.ISO_8859_1).indexOf("abcdef")
        bytes[at] = 'z'.code.toByte()

        refusedFile(PackProblem.ARCHIVE_DAMAGED, File(folder.newFolder(), "a.zip").apply { writeBytes(bytes) })
    }

    @Test
    fun aDeeperFolderOrASecondFolderIsRefused() {
        refused(PackProblem.NESTED_DIRECTORY, item("p/q/plugin.toml", "a"))
        refused(PackProblem.NESTED_DIRECTORY, item("p/plugin.toml", "a"), item("q/x.txt", "b"))
        refused(PackProblem.NESTED_DIRECTORY, item("plugin.toml", "a"), item("q/x.txt", "b"))
        refused(PackProblem.NESTED_DIRECTORY, item("plugin.toml", "a"), ZipItem("empty/"))
    }

    @Test
    fun filesLargerThanOneReadComeOutWhole() {
        val body = ByteArray(200_000) { (it * 31 + it / 977).toByte() }
        val target = folder.newFolder()

        PackArchive.extract(
            folder.newFile().writeZip(listOf(ZipItem("stored", body), ZipItem("squeezed", body, deflated = true))),
            "a.zip",
            target
        )

        assertArrayEquals(body, File(target, "stored").readBytes())
        assertArrayEquals(body, File(target, "squeezed").readBytes())
    }
}
