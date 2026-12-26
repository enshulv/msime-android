package app.msime.android.ime

import app.msime.android.testing.FakePreferences
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SchemeSettingsTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val prefs = FakePreferences()

    private fun read() = SchemeSettings.read(prefs, folder.root)

    private fun file(path: String, text: String) = File(folder.root, path).apply {
        parentFile?.mkdirs()
        writeText(text)
    }

    @Test
    fun defaultsLoadNoTableAndNoLayout() {
        val settings = read()
        assertEquals("", settings.quanpinTable)
        assertEquals("", settings.shuangpinTable)
        assertNull(settings.layout)
        assertEquals("", settings.layoutId)
    }

    @Test
    fun eachSchemeLoadsItsOwnTableOnceSwitchedOn() {
        prefs.values["helpcode.quanpin_helpcode"] = true
        prefs.values["helpcode.shuangpin_mid_sentence_helpcode"] = true
        val settings = read()
        assertEquals(File(folder.root, "helpcode/ziranma.txt").path, settings.quanpinTable)
        assertEquals(File(folder.root, "helpcode/lantian.txt").path, settings.shuangpinTable)
    }

    @Test
    fun aCustomTableThatIsGoneFallsBackToLantian() {
        prefs.values["helpcode.quanpin_helpcode"] = true
        prefs.values["helpcode.quanpin_helpcode_schema"] = "custom/mine"
        assertEquals(File(folder.root, "helpcode/lantian.txt").path, read().quanpinTable)
        val mine = file("helpcode/custom/mine.txt", "啊=ab\n")
        assertEquals(mine.path, read().quanpinTable)
    }

    @Test
    fun replacingATableUnderTheSameNameChangesItsVersion() {
        prefs.values["helpcode.quanpin_helpcode"] = true
        prefs.values["helpcode.quanpin_helpcode_schema"] = "custom/mine"
        file("helpcode/custom/mine.txt", "啊=ab\n")
        val before = read().tableVersions
        assertEquals(before, read().tableVersions)
        file("helpcode/custom/mine.txt", "啊=cd\n阿=ek\n")
        assertNotEquals(before, read().tableVersions)
    }

    @Test
    fun theSelectedLayoutIsReadFromItsFile() {
        file("shuangpin/custom/mine.toml", "name = \"x\"\n")
        prefs.values["android.shuangpin_custom"] = "custom/mine"
        val settings = read()
        assertEquals("custom/mine", settings.layoutId)
        assertEquals("name = \"x\"\n", settings.layout)
    }

    @Test
    fun aMissingOrEscapingLayoutIsSelectedWithoutText() {
        file("secret.toml", "x")
        for (id in listOf("custom/gone", "custom/../../secret", "custom/.hidden")) {
            prefs.values["android.shuangpin_custom"] = id
            assertEquals(id, read().layoutId)
            assertNull(read().layout)
        }
    }

    @Test
    fun preeditShowsFullPinyinWhereAsked() {
        val full = { "ni'hao" }
        assertEquals(Preedit("nihc", "nihc"), choosePreedit("nihc", full, "shuangpin", false))
        assertEquals(Preedit("nihc", "ni'hao"), choosePreedit("nihc", full, "shuangpin", true))
        assertEquals(Preedit("ni'hao", "ni'hao"), choosePreedit("nihc", full, "quanpin", false))
    }
}
