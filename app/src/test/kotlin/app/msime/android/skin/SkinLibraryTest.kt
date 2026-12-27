package app.msime.android.skin

import java.io.File
import java.nio.file.Files
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SkinLibraryTest {
    private val root = Files.createTempDirectory("skins").toFile()
    private val directory = File(root, "keyboard_skins")
    private var now = 1000L
    private val library = SkinLibrary(directory) { now }

    @After
    fun tearDown() {
        root.deleteRecursively()
    }

    private fun reopened() = SkinLibrary(directory) { now }

    private fun names(of: SkinLibrary = library) = of.list().map { it.name }

    private val red = SkinDesign(accent = 0xFF0000)
    private val blue = SkinDesign(accent = 0x0000FF)

    private fun entry(id: String, name: String, design: SkinDesign, updatedAt: Long = 0): JSONObject =
        JSONObject().put("id", id).put("name", name).put("updated_at", updatedAt)
            .put("design", design.toJson(photo = true))

    private fun file(vararg entries: JSONObject) = JSONArray(entries.toList()).toString()

    @Test
    fun aSavedSkinIsReadBackByAnotherInstance() {
        val id = library.save("  红  ", FULL_DESIGN)!!

        assertEquals(listOf(SkinEntry(id, "红", 1000)), reopened().list())
        assertEquals(FULL_DESIGN, reopened().design(id))
    }

    @Test
    fun savingOverAnIdReplacesItWhereItStands() {
        val first = library.save("一", red)!!
        library.save("二", blue)
        now = 2000

        assertEquals(first, library.save("一改", blue, first))

        assertEquals(listOf("一改", "二"), names(reopened()))
        assertEquals(blue, reopened().design(first))
        assertEquals(2000L, reopened().list().first().updatedAt)
    }

    @Test
    fun theSkinInUseIsTheSameInstanceUntilItChanges() {
        val id = library.save("一", FULL_DESIGN)!!
        val other = library.save("二", red)!!
        val first = library.current(id)
        assertEquals(FULL_DESIGN, first)
        assertEquals(red, library.current(other))

        assertSame(first, reopened().current(id))
        reopened().save("一", blue, id)

        assertEquals(blue, reopened().current(id))
        library.delete(id)
        assertNull(library.current(id))
    }

    @Test
    fun aFileRewrittenBehindTheLibraryIsReadAgain() {
        val id = library.save("一", red)!!
        assertEquals(red, library.current(id))
        val file = directory.listFiles()!!.single { it.name != "index.json" }

        file.writeText(file.readText().replace("16711680", "255"))
        file.setLastModified(file.lastModified() + 2000)

        assertEquals(blue, library.current(id))
    }

    @Test
    fun anIdFromElsewhereNeverBecomesAFileOutsideTheFolder() {
        val id = "../../escape/a:b"

        assertEquals(id, library.save("外来", red, id))

        assertEquals(red, reopened().design(id))
        assertEquals(listOf(directory), root.listFiles()!!.toList())
        assertTrue(directory.walk().filter { it.isFile }.all { it.parentFile == directory })
    }

    @Test
    fun namesAreOneToThirtyTwoCharactersAfterTrimming() {
        assertNull(library.save("   ", red))
        assertNull(library.save("字".repeat(33), red))
        assertNotNull(library.save("字".repeat(32), red))
        assertNotNull(library.save("👨‍👩‍👧".repeat(32), red))
        val id = library.save("短", red)!!
        assertFalse(library.rename(id, ""))
        assertFalse(library.rename(id, "字".repeat(33)))
        assertTrue(library.rename(id, " 新名 "))
        assertEquals("新名", reopened().list().last().name)
        assertFalse(library.rename("absent", "名"))
    }

    @Test
    fun aDeletedSkinIsGoneFromTheListAndTheDisk() {
        val keep = library.save("留", red)!!
        val gone = library.save("删", blue)!!
        assertEquals(blue, library.design(gone))
        val before = directory.walk().filter { it.isFile }.count()

        assertTrue(library.delete(gone))

        assertEquals(listOf("留"), names(reopened()))
        assertNull(library.design(gone))
        assertEquals(red, reopened().design(keep))
        assertEquals(before - 1, directory.walk().filter { it.isFile }.count())
        assertFalse(library.delete(gone))
    }

    @Test
    fun theLibraryHoldsTwoHundredSkinsAndStillReplacesById() {
        val ids = (1..200).map { library.save("s$it", red)!! }

        assertNull(library.save("多一套", red))
        assertEquals(ids[0], library.save("换", blue, ids[0]))
        assertEquals(200, library.list().size)
        val outcome = library.importAll(file(entry("new", "新", blue)), "（导入）")!!
        assertEquals(0, outcome.added)
        assertEquals(1, outcome.failed)
        library.delete(ids[1])
        assertNotNull(library.save("多一套", red))
    }

    @Test
    fun aDamagedIndexIsKeptAsideAndTheSkinsAreFoundAgain() {
        val first = library.save("一", red)!!
        now = 2000
        val second = library.save("二", FULL_DESIGN)!!
        File(directory, "index.json").writeText("[{")

        assertEquals(listOf("一", "二"), names(reopened()))
        assertEquals(red, reopened().design(first))
        assertEquals(FULL_DESIGN, reopened().design(second))
        assertEquals("[{", File(directory, "index.json.broken").readText())
    }

    @Test
    fun aDamagedSkinFileLosesOnlyThatSkin() {
        val first = library.save("一", red)!!
        val second = library.save("二", blue)!!
        directory.listFiles()!!.single { it.readText().contains(first) && it.name != "index.json" }.writeText("{")

        assertNull(reopened().design(first))
        assertEquals(blue, reopened().design(second))
        assertEquals(listOf("一", "二"), names(reopened()))
    }

    @Test
    fun aHalfWrittenSaveLeavesTheEarlierContent() {
        val id = library.save("一", red)!!
        for (file in directory.listFiles()!!) File(file.path + ".new").writeText("{")

        assertEquals(listOf("一"), names(reopened()))
        assertEquals(red, reopened().design(id))
    }

    @Test
    fun anExportOfOneSkinIsTheArrayTheReleasedAppReads() {
        val id = library.save("照片皮肤", FULL_DESIGN)!!
        library.save("别的", red)

        val text = library.export(id)!!

        assertTrue(text.endsWith("\n"))
        val array = JSONArray(text)
        assertEquals(1, array.length())
        val item = array.getJSONObject(0)
        assertEquals(setOf("id", "name", "updated_at", "design"), item.keys().asSequence().toSet())
        assertEquals(id, item.getString("id"))
        assertEquals("照片皮肤", item.getString("name"))
        assertEquals(1000L, item.getLong("updated_at"))
        assertEquals(FULL_DESIGN, SkinDesign.fromStored(item.getJSONObject("design")))
        assertNull(library.export("absent"))
    }

    @Test
    fun everythingExportedComesBackInOrderIntoAnEmptyLibrary() {
        val first = library.save("一", FULL_DESIGN)!!
        val second = library.save("二", red)!!
        val other = SkinLibrary(File(root, "other")) { 5 }

        val outcome = other.importAll(library.exportAll(), "（导入）")!!

        assertEquals(
            ImportOutcome(added = 2, skipped = 0, failed = 0, ids = mapOf(first to first, second to second)),
            outcome
        )
        assertEquals(library.list(), other.list())
        assertEquals(FULL_DESIGN, other.design(first))
    }

    @Test
    fun theSameContentIsSkipped() {
        library.save("一", red, "a")

        val outcome = library.importAll(file(entry("a", "换了名", red)), "（导入）")!!

        assertEquals(1, outcome.skipped)
        assertEquals(0, outcome.added)
        assertEquals(listOf("一"), names())
    }

    @Test
    fun differentContentUnderTheSameIdIsKeptAsASecondSkin() {
        library.save("一", FULL_DESIGN, "a")
        val incoming = file(entry("a", "一", FULL_DESIGN.copy(photo = null)))

        val outcome = library.importAll(incoming, "（导入）")!!

        assertEquals(1, outcome.added)
        assertEquals(listOf("一", "一（导入）"), names())
        assertEquals(FULL_DESIGN, library.design("a"))
        val copy = outcome.ids.getValue("a")
        assertNotEquals("a", copy)
        assertEquals(FULL_DESIGN.copy(photo = null), library.design(copy))

        val again = library.importAll(incoming, "（导入）")!!

        assertEquals(1, again.skipped)
        assertEquals(2, library.list().size)
        assertEquals(copy, again.ids.getValue("a"))
    }

    @Test
    fun aLongNameIsShortenedToFitTheCopySuffix() {
        library.save("字".repeat(32), red, "a")

        library.importAll(file(entry("a", "字".repeat(32), blue)), "（导入）")

        assertEquals("字".repeat(28) + "（导入）", names().last())
    }

    @Test
    fun unusableEntriesAreCountedAndTheRestComeIn() {
        val text = JSONArray()
            .put(JSONObject().put("name", "无号").put("design", JSONObject()))
            .put(JSONObject().put("id", "").put("name", "空号").put("design", JSONObject()))
            .put(JSONObject().put("id", "n").put("design", JSONObject()))
            .put(entry("long", "字".repeat(33), red))
            .put(JSONObject().put("id", "d").put("name", "无设计").put("design", "x"))
            .put(7)
            .put(entry("ok", "好", red, 42))
            .toString()

        val outcome = library.importAll(text, "（导入）")!!

        assertEquals(1, outcome.added)
        assertEquals(6, outcome.failed)
        assertEquals(listOf(SkinEntry("ok", "好", 42)), library.list())
    }

    @Test
    fun aFileThatIsNotAnArrayChangesNothing() {
        library.save("一", red)
        for (text in listOf("", "{}", "[", "not json", entry("a", "单个", red).toString())) {
            assertNull(text, library.importAll(text, "（导入）"))
        }
        assertNull(library.importAll("[" + " ".repeat(MAX_IMPORT_CHARS) + "]", "（导入）"))
        assertEquals(listOf("一"), names())
    }

    @Test
    fun aFileNestedTooDeeplyOrWithTooManyItemsIsRefusedBeforeItIsRead() {
        val library = SkinLibrary(Files.createTempDirectory("guard").toFile())
        val deep = """[{"id":"a","name":"n","design":{"x":""" + "[".repeat(1_000_000)

        assertNull(library.importAll(deep, "x"))
        assertNull(library.importAll("[" + "0,".repeat(200_000) + "0]", "x"))
        assertNull(library.importAll("[" + "{},".repeat(2_000) + "{}]", "x"))
    }

    @Test
    fun aFileNestedPastThirtyTwoLevelsIsRefused() {
        fun nested(levels: Int, name: String = "n") =
            """[{"id":"a","name":"$name","design":{"x":""" + "[".repeat(levels - 3) + "]".repeat(levels - 3) + "}}]"
        val library = SkinLibrary(Files.createTempDirectory("depth").toFile())

        assertNull(library.importAll(nested(33), "x"))
        assertEquals(1, library.importAll(nested(32), "x")!!.added)
        assertEquals(1, library.importAll(nested(32, "[".repeat(32)).replace("\"a\"", "\"b\""), "x")!!.added)
    }

    @Test
    fun aQuoteThatCouldHideTheNestingFromTheCheckIsRefused() {
        val library = SkinLibrary(Files.createTempDirectory("hidden").toFile())
        val deep = "[".repeat(1_400)

        for (opening in listOf("""[a",""", """[/*"*/""", "[#\"\n", "[//'\n")) {
            assertNull(opening, library.importAll(opening + deep, "x"))
        }
    }

    @Test
    fun bracketsInsideAStringAndAShallowCommentDoNotRefuseAFile() {
        val library = SkinLibrary(Files.createTempDirectory("lenient").toFile())
        val brackets = "[".repeat(2_000)

        val text = """[/* mine */{"id":"a","name":"n","design":{"note":"$brackets"}}]"""

        assertEquals(1, library.importAll(text, "x")!!.added)
    }

    @Test
    fun aDamagedIndexThatCannotBeRewrittenStillServesItsSkins() {
        val folder = Files.createTempDirectory("full").toFile()
        val library = SkinLibrary(folder)
        val id = library.save("a", SkinDesign(accent = 1))!!
        File(folder, "index.json").writeText("[{")
        File(folder, "index.json.broken").mkdirs()
        File(folder, "index.json.new").mkdirs()

        assertEquals(SkinDesign(accent = 1), library.current(id))
        assertEquals(listOf("a"), library.list().map { it.name })
    }

    @Test
    fun aNameOrAnIdFarTooLongIsRefused() {
        val library = SkinLibrary(Files.createTempDirectory("long").toFile())
        val name = "a" + "\u0301".repeat(5_000)

        val outcome = library.importAll(
            """[{"id":"a","name":"$name","design":{}},{"id":"${"i".repeat(129)}","name":"n","design":{}},""" +
                """{"id":"b\u0001","name":"n","design":{}}]""",
            "x"
        )!!

        assertEquals(0 to 3, outcome.added to outcome.failed)
        assertNull(library.save(name, SkinDesign()))
        assertNull(library.save("n", SkinDesign(), "i".repeat(129)))
    }

    @Test
    fun aCopyOfASkinWithTheLongestIdIsStillKeptOnce() {
        val library = SkinLibrary(Files.createTempDirectory("copy").toFile())
        val id = "i".repeat(128)
        library.save("n", SkinDesign(accent = 1), id)
        val file = """[{"id":"$id","name":"n","design":{"accent":2}}]"""

        assertEquals(1, library.importAll(file, "x")!!.added)
        assertEquals(1, library.importAll(file, "x")!!.skipped)
        assertTrue(library.list().all { it.id.length <= 128 })
    }

    @Test
    fun aSkinThatCannotBeReadIsNotReadAgainUntilTheLibraryChanges() {
        val folder = Files.createTempDirectory("unreadable").toFile()
        val library = SkinLibrary(folder)
        val id = checkNotNull(library.save("坏", SkinDesign()))
        folder.listFiles().orEmpty().single { it.name != "index.json" }.writeText("broken")
        var reads = 0
        SkinLibrary.onRead = { reads++ }
        try {
            repeat(49) { assertNull(library.current(id)) }
            assertEquals(1, reads)

            library.save("好", SkinDesign(), id)
            assertNotNull(library.current(id))
            assertEquals(2, reads)
        } finally {
            SkinLibrary.onRead = {}
        }
    }
}
