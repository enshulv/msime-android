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
        assertEquals(File(folder.root, "helpcode/ziranma.txt").path, settings.shuangpinTable)
    }

    @Test
    fun aCustomTableThatIsGoneFallsBackToZiranma() {
        prefs.values["helpcode.quanpin_helpcode"] = true
        prefs.values["helpcode.quanpin_helpcode_schema"] = "custom/mine"
        assertEquals(File(folder.root, "helpcode/ziranma.txt").path, read().quanpinTable)
        val mine = file("helpcode/custom/mine.txt", "啊=ab\n")
        assertEquals(mine.path, read().quanpinTable)
    }

    @Test
    fun aStoredShuangpinTableSurvivesTheChangedDefault() {
        prefs.values["helpcode.shuangpin_helpcode"] = true
        prefs.values["helpcode.shuangpin_helpcode_schema"] = "xiaohe"
        assertEquals(File(folder.root, "helpcode/xiaohe.txt").path, read().shuangpinTable)
        assertEquals("xiaohe", prefs.values["helpcode.shuangpin_helpcode_schema"])
    }

    @Test
    fun aStoredLantianLoadsNothingUnlessATableOfThatNameWasImported() {
        prefs.values["helpcode.shuangpin_helpcode"] = true
        prefs.values["helpcode.shuangpin_helpcode_schema"] = "lantian"
        file("helpcode/lantian.txt", "啊=ab\n")
        assertEquals("", read().shuangpinTable)
        val mine = file("helpcode/custom/lantian.txt", "啊=ab\n")
        assertEquals(mine.path, read().shuangpinTable)
    }

    @Test
    fun aTableNoLongerShippedLoadsNothingEvenWithAnOldCopyOnTheDevice() {
        prefs.values["helpcode.quanpin_helpcode"] = true
        prefs.values["helpcode.shuangpin_helpcode"] = true
        prefs.values["helpcode.quanpin_helpcode_schema"] = "jiajia"
        prefs.values["helpcode.shuangpin_helpcode_schema"] = "shouyouplus"
        file("helpcode/jiajia.txt", "啊=ab\n")
        file("helpcode/shouyouplus.txt", "啊=ab\n")
        val settings = read()
        assertEquals("", settings.quanpinTable)
        assertEquals("", settings.shuangpinTable)
        assertEquals("jiajia", prefs.values["helpcode.quanpin_helpcode_schema"])
        assertEquals("shouyouplus", prefs.values["helpcode.shuangpin_helpcode_schema"])
    }

    @Test
    fun anImportedTableWithTheSameNameTakesOverFromOneNoLongerShipped() {
        prefs.values["helpcode.quanpin_helpcode"] = true
        prefs.values["helpcode.quanpin_helpcode_schema"] = "jiajia"
        val mine = file("helpcode/custom/jiajia.txt", "啊=ab\n")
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

    @Test
    fun swappedLettersMarksWhereTheReadingDiffersFromTheKeys() {
        assertEquals(listOf(0, 8), swappedLetters("eomenjodian", "wo men ji dian", "wo'men'ji'dian"))
        assertEquals(
            emptyList<Int>(),
            swappedLetters("mingtiaanzaoshang", "ming tian zao shang", "ming'tian'zao'shang")
        )
        assertEquals(listOf(0), swappedLetters("ningtianzzaoshang", "ming tian zao shang", "ming'tian'zao'shang"))
        assertEquals(emptyList<Int>(), swappedLetters("nihao", "ni hao", "ni'hao"))
        assertEquals(emptyList<Int>(), swappedLetters("nihc", "ni hc", "ni'hao"))
        assertEquals(emptyList<Int>(), swappedLetters("NIhao", "ni hao", "ni'hao"))
    }

    @Test
    fun swappedLettersAlignWithTheKeysStillBeingSpelledAfterAPick() {
        val shown = Preedit("jo'dian", "ji'dian", swapped = listOf(1)).after("我们")
        assertEquals(listOf(4), shown.swapped)
        assertEquals(listOf(1), swappedLetters("womenjodian", "ji dian", "ji'dian"))
    }
}
