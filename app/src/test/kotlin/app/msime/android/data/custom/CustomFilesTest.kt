package app.msime.android.data.custom

import java.io.File
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CustomFilesTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val directory by lazy { File(folder.root, "layouts") }
    private val files by lazy { CustomFiles(directory, "toml") }

    @Test
    fun aMissingDirectoryHoldsNothing() {
        assertEquals(emptyList<String>(), files.names())
        assertNull(files.read("a"))
        assertFalse(directory.exists())
    }

    @Test
    fun writingKeepsTheBytesAndListsNamesInOrder() {
        val bytes = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte(), 13, 10)
        assertTrue(files.write("b", bytes))
        assertTrue(files.write("a", byteArrayOf(1)))
        File(directory, "other.txt").writeText("x")
        assertEquals(listOf("a", "b"), files.names())
        assertArrayEquals(bytes, files.read("b"))
        assertEquals(setOf("a.toml", "b.toml", "other.txt"), directory.list()!!.toSet())
    }

    @Test
    fun aFailedWriteLeavesTheOldContent() {
        assertTrue(files.write("a", byteArrayOf(1)))
        File(directory, "a.toml.tmp").mkdirs()
        assertFalse(files.write("a", byteArrayOf(2)))
        assertArrayEquals(byteArrayOf(1), files.read("a"))
    }

    @Test
    fun namesThatLeaveTheDirectoryAreRefused() {
        File(folder.root, "outside.toml").writeText("secret")
        assertNull(files.read("../outside"))
        assertFalse(files.write("../outside", byteArrayOf(1)))
        assertFalse(files.delete("../outside"))
        assertEquals("secret", File(folder.root, "outside.toml").readText())
    }

    @Test
    fun deletingRemovesOnlyThatFile() {
        files.write("a", byteArrayOf(1))
        files.write("b", byteArrayOf(1))
        assertTrue(files.delete("a"))
        assertEquals(listOf("b"), files.names())
    }

    @Test
    fun aNameComesFromTheFileNameWithoutItsExtension() {
        assertEquals("我的双拼", CustomName.fromFileName("我的双拼.toml"))
        assertEquals("a.b", CustomName.fromFileName("a.b.TOML"))
        assertEquals("plain", CustomName.fromFileName("plain"))
    }

    @Test
    fun hiddenAndReservedNamesAreRefused() {
        val refused = listOf(
            ".toml", ".hidden.toml", "a/b.toml", "a\\b", "a:b", "a*b",
            "a?b", "a\"b", "a<b", "a>b", "a|b", "", "a\nb"
        )
        for (name in refused) assertNull(name, CustomName.fromFileName(name))
        assertNull(CustomName.fromFileName("x".repeat(101) + ".toml"))
    }

    @Test
    fun readingStopsAtTheLimit() {
        assertArrayEquals(ByteArray(4), readAtMost(ByteArray(4).inputStream(), 4))
        assertNull(readAtMost(ByteArray(5).inputStream(), 4))
    }
}
