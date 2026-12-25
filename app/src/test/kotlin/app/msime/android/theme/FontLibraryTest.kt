package app.msime.android.theme

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FontLibraryTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val library by lazy {
        FontLibrary(folder.root.resolve("fonts"), limit = 8) { it.readText().startsWith("font") }
    }

    private fun import(name: String, content: String) = library.import(name, content.byteInputStream())

    private fun stored() = folder.root.resolve("fonts").listFiles().orEmpty().map(File::getName).sorted()

    @Test
    fun aReadableFontIsCopiedIn() {
        assertEquals(FontImport.Added("custom:a.ttf"), import("a.ttf", "font 1"))
        assertEquals("font 1", library.file("custom:a.ttf")?.readText())
    }

    @Test
    fun aFontPastTheLimitIsRefusedAndLeavesNothing() {
        assertEquals(FontImport.TooLarge, import("a.ttf", "font 1234"))
        assertEquals(emptyList<String>(), stored())
    }

    @Test
    fun anUnreadableFontKeepsTheOneAlreadyThere() {
        import("a.ttf", "font 1")
        assertEquals(FontImport.Unreadable, import("a.ttf", "junk"))
        assertEquals("font 1", library.file("custom:a.ttf")?.readText())
        assertEquals(listOf("a.ttf"), stored())
    }

    @Test
    fun onlyTtfAndOtfAreTaken() {
        assertEquals(FontImport.Unreadable, import("a.exe", "font"))
    }

    @Test
    fun aNameCannotLeaveTheDirectory() {
        assertEquals(FontImport.Added("custom:b.otf"), import("../../b.otf", "font"))
        assertEquals(listOf("b.otf"), stored())
    }

    @Test
    fun aMissingOrForeignChoiceHasNoFile() {
        assertEquals(null, library.file("custom:gone.ttf"))
        assertEquals(null, library.file("custom:../secret"))
        assertEquals(null, library.file("Noto Sans SC"))
    }
}
