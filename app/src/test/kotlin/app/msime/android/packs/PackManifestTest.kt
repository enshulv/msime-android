package app.msime.android.packs

import java.io.File
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PackManifestTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun read(manifest: String, vararg files: Pair<String, ByteArray>): Pack =
        PackManifest.read(folder.newFolder().pack(manifest, *files))

    private fun refusedAt(problem: PackProblem, directory: File, shown: String) {
        try {
            PackManifest.read(directory)
            fail("accepted: $shown")
        } catch (error: PackException) {
            assertEquals("$shown ${error.message}", problem, error.problem)
        }
    }

    private fun refused(problem: PackProblem, manifest: String, vararg files: Pair<String, ByteArray>) =
        refusedAt(problem, folder.newFolder().pack(manifest, *files), manifest.take(400))

    private fun phrase(rows: String, extra: String = "") = manifest("phrase_table", "demo", rows, extra = extra)

    private val row = "[[phrases]]\nkey = \"dz\"\ntext = \"地址\""

    @Test
    fun aPhraseTableKeepsItsFields() {
        val pack = read(phraseManifest())
        val content = pack.content as PackContent.PhraseList
        assertEquals(PackKind.PHRASE_TABLE, pack.kind)
        assertEquals(listOf("demo", "示例包", "CC0-1.0"), listOf(pack.id, pack.name, pack.license))
        assertEquals("dz 示例路 2 号 2", content.phrases.single().run { "$code $text $position" })
    }

    @Test
    fun commonFieldsAreBounded() {
        val valid = phraseManifest()
        refused(PackProblem.FIELD, valid.replace("schema_version = 1", "schema_version = 2"))
        refused(PackProblem.FIELD, valid.replace("schema_version = 1", "schema_version = \"1\""))
        refused(PackProblem.FIELD, valid.replace("kind = \"phrase_table\"", "kind = \"theme\""))
        for (id in listOf("", "-a", "A", "a b", "a/b", "a".repeat(65))) refused(PackProblem.FIELD, phraseManifest(id))
        refused(PackProblem.FIELD, valid.replace("name = \"示例包\"", "name = \" \""))
        refused(PackProblem.FIELD, valid.replace("示例包", "汉".repeat(27)))
        refused(PackProblem.FIELD, valid.replace("version = \"1.0.0\"", "version = \"${"1".repeat(33)}\""))
        refused(PackProblem.FIELD, valid.replace("license = \"CC0-1.0\"", "license = \"CC0/1.0\""))
        refused(PackProblem.FIELD, valid.replace("version = \"1.0.0\"\n", ""))
        refused(PackProblem.FIELD, phrase(row, "author = \"\""))
        refused(PackProblem.FIELD, phrase(row, "author = \"${"a".repeat(121)}\""))
        refused(PackProblem.FIELD, phrase(row, "description = \"a\\tb\""))
        refused(PackProblem.FIELD, phrase(row, "permissions = [\"net\"]"))
        read(phrase(row, "permissions = []\nauthor = \"someone\""))
    }

    @Test
    fun anUnknownKeyAnywhereRefusesThePack() {
        refused(PackProblem.UNKNOWN_KEY, phrase(row, "homepage = \"x\""))
        refused(PackProblem.UNKNOWN_KEY, phrase("$row\nnote = \"x\""))
        refused(
            PackProblem.UNKNOWN_KEY,
            soundManifest(sounds = "default = \"key.wav\"\ntab = \"key.wav\""),
            "key.wav" to wave()
        )
    }

    @Test
    fun anUnreadableOrOversizedManifestIsRefused() {
        refused(PackProblem.MANIFEST_UNREADABLE, "kind = ")
        refused(PackProblem.MANIFEST_TOO_LARGE, "#".repeat(256 * 1024 + 1))
        refusedAt(PackProblem.NO_MANIFEST, folder.newFolder().pack(mapOf("x.txt" to ByteArray(1))), "no manifest")
    }

    @Test
    fun theDirectoryHoldsOnlyThePackAndItsNotes() {
        read(phraseManifest(), "README.md" to ByteArray(64 * 1024), ".hidden" to ByteArray(1))
        refused(PackProblem.PACK_FILES, phraseManifest(), "README.md" to ByteArray(64 * 1024 + 1))
        refused(PackProblem.PACK_FILES, phraseManifest(), "extra.bin" to ByteArray(1))
        for (name in listOf("说明.txt", "a b.txt", "_a.txt", "con.txt", "lpt1.md", "a".repeat(61) + ".txt")) {
            refused(PackProblem.PACK_FILES, phraseManifest(), name to ByteArray(1))
        }
        val many = (1..15).map { "n$it.txt" to ByteArray(1) }.toTypedArray()
        read(phraseManifest(), *many)
        refused(PackProblem.PACK_FILES, phraseManifest(), *many, "n16.txt" to ByteArray(1))
        val withFolder = folder.newFolder().pack(phraseManifest())
        File(withFolder, "sub").mkdirs()
        refusedAt(PackProblem.PACK_FILES, withFolder, "subfolder")
    }

    @Test
    fun phraseRows() {
        refused(PackProblem.FIELD, phrase("phrases = []"))
        for (bad in listOf("key = \"A\"", "key = \"\"", "key = \"${"a".repeat(33)}\"")) {
            refused(PackProblem.FIELD, phrase("[[phrases]]\n$bad\ntext = \"x\""))
        }
        for (bad in listOf("\" \"", "\"a\\nb\"", "\"${"a".repeat(200)}\"")) {
            refused(PackProblem.FIELD, phrase("[[phrases]]\nkey = \"a\"\ntext = $bad"))
        }
        for (bad in listOf("0", "101", "\"2\"")) refused(PackProblem.FIELD, phrase("$row\nposition = $bad"))
        refused(PackProblem.FIELD, phrase("$row\n$row"))
        val many = (0 until 2000).joinToString("\n") { "[[phrases]]\nkey = \"a\"\ntext = \"$it\"" }
        read(phrase(many))
        refused(PackProblem.FIELD, phrase("$many\n$row"))
    }

    @Test
    fun commandRows() {
        fun rows(trigger: String = "sig", title: String = "签名", template: String = "x") = manifest(
            "command_table",
            "cmd",
            "[[commands]]\ntrigger = \"$trigger\"\ntitle = \"$title\"\ntemplate = '$template'"
        )
        read(rows(template = "{date:%Y年%-m月%_d日} {time} {weekday} 100%"))
        refused(PackProblem.FIELD, manifest("command_table", "cmd", "commands = []"))
        for (trigger in listOf("", "S", "a1", "a".repeat(33))) refused(PackProblem.FIELD, rows(trigger = trigger))
        refused(PackProblem.FIELD, rows(title = "汉".repeat(17)))
        val templates = listOf(
            " ", "x".repeat(200), "{name}", "{", "}", "{{date}}", "{date", "{weekday:%a}", "{date:%n}",
            "{date:%s}", "{date:%Z}", "{date:%Q}", "{time:%}", "{time:%-}", "{date}".repeat(20)
        )
        for (template in templates) refused(PackProblem.FIELD, rows(template = template))
        refused(PackProblem.UNKNOWN_KEY, rows() + "\nicon = \"x\"")
        refused(PackProblem.FIELD, rows() + "\n[[commands]]\ntrigger = \"sig\"\ntitle = \"a\"\ntemplate = \"b\"")
    }

    @Test
    fun templatesExpandAsTheReleasedAppDid() {
        val moment = LocalDateTime.of(2026, 9, 30, 23, 5, 9)
        fun expand(template: String) = CommandTemplate.parse(template)!!.expand(moment)
        assertEquals("2026-09-30 23:05 星期三", expand("{date} {time} {weekday}"))
        assertEquals("9月30日 4 3", expand("{date:%-m月%e日} {date:%w %u}"))
        assertEquals("Wed Sep 30 23:05:09 2026", expand("{date:%c}"))
        assertEquals("09/30/26 11:05:09 PM pm", expand("{date:%D} {time:%r %P}"))
        assertEquals("2026 26 39 40 39 273", expand("{date:%G %g %U %V %W %j}"))
    }

    @Test
    fun symbolGroups() {
        fun group(body: String) = manifest("symbol_set", "s", "[[groups]]\n$body")
        val valid = "tab = \"symbols\"\ntitle = \"箭头\"\nitems = [\"→\"]"
        read(group("$valid\nkeywords = \"arrow\""))
        refused(PackProblem.FIELD, group(valid.replace("symbols", "emoji")))
        refused(PackProblem.FIELD, group(valid.replace("箭头", "汉".repeat(17))))
        refused(PackProblem.FIELD, group("$valid\nkeywords = \" \""))
        refused(PackProblem.FIELD, group("$valid\nkeywords = \"${"a".repeat(257)}\""))
        for (items in listOf("[]", "[\" \"]", "[1]", "[\"a\", \"a\"]", "[\"${"a".repeat(65)}\"]")) {
            refused(PackProblem.FIELD, group(valid.replace("[\"→\"]", items)))
        }
        refused(PackProblem.FIELD, group("$valid\n[[groups]]\n$valid"))
        fun groups(count: Int, items: Int) = manifest(
            "symbol_set",
            "s",
            (1..count).joinToString("\n") { index ->
                "[[groups]]\ntab = \"symbols\"\ntitle = \"t$index\"\nitems = [${(1..items).joinToString { "\"$it\"" }}]"
            }
        )
        read(groups(4, 512))
        refused(PackProblem.FIELD, groups(5, 512))
        refused(PackProblem.FIELD, groups(33, 1))
        refused(PackProblem.FIELD, groups(1, 513))
    }

    @Test
    fun soundSamples() {
        read(soundManifest(), "key.wav" to wave())
        refused(PackProblem.FIELD, soundManifest(sounds = "space = \"key.wav\""), "key.wav" to wave())
        refused(PackProblem.DATA_FILE, soundManifest())
        refused(PackProblem.DATA_FILE, soundManifest(), "key.wav" to "OggS00000000".toByteArray())
        refused(PackProblem.DATA_FILE, soundManifest(sounds = "default = \"key.mp3\""), "key.mp3" to wave())
        refused(PackProblem.DATA_FILE, soundManifest(), "key.wav" to wave(512 * 1024))
        refused(PackProblem.FIELD, soundManifest() + "\n[sequence]\nnotes = []", "key.wav" to wave())
        refused(PackProblem.PACK_FILES, soundManifest(), "key.wav" to wave(), "other.wav" to wave())
    }

    @Test
    fun helpcodeTables() {
        val helpcode = manifest("helpcode", "custom-a", "[helpcode]\ntable = \"table.txt\"")
        read(helpcode, "table.txt" to "\uFEFF# name: x\r\n\r\n阿=ek\r\n啊=k\r\n".toByteArray())
        for (bad in listOf("阿=", "阿=E", "阿阿=ek", " ", "# only", "阿 ek")) {
            refused(PackProblem.DATA_FILE, helpcode, "table.txt" to bad.toByteArray())
        }
        val mixed = "阿=ek\n写坏的一行\n啊=abc\n阿=a\n啊=E\n".toByteArray()
        read(helpcode, "table.txt" to mixed)
        val otherEncoding = "a=bc\n".toByteArray() + "啊=ek\n".toByteArray(charset("GBK"))
        refused(PackProblem.DATA_FILE, helpcode, "table.txt" to otherEncoding)
        refused(PackProblem.DATA_FILE, helpcode, "table.txt" to ByteArray(1024 * 1024 + 1))
        refused(PackProblem.DATA_FILE, helpcode, "table.txt" to ByteArray(0))
    }

    @Test
    fun wordbooks() {
        fun book(id: String = "cet", name: String = "词书") =
            manifest("wordbook", id, "[wordbook]\nfile = \"words.tsv\"", name = name)
        val table = "words.tsv" to "a\t甲\nb\t/b/\t乙\n".toByteArray()
        read(book(), table)
        for (bad in listOf("a", "a\tb\tc\td", "a\t", "\t甲", "a\t甲\na\t乙", "${"a".repeat(65)}\t甲", "# none")) {
            refused(PackProblem.DATA_FILE, book(), "words.tsv" to bad.toByteArray())
        }
        for (id in listOf("a.b", "a_b", "a-", "a".repeat(60))) refused(PackProblem.FIELD, book(id = id), table)
        refused(PackProblem.FIELD, book(name = "词".repeat(65)), table)
    }

    @Test
    fun theKindsThisAppDoesNotUseAreRecognised() {
        for (kind in listOf("music", "effect", "script")) {
            assertEquals(false, read(manifest(kind, "m", "[$kind]\nx = 1")).usable)
        }
        assertEquals(false, read(manifest("sound", "melody", "mode = \"sequence\"")).usable)
    }

    @Test
    fun aNumberTooLongToBeOneIsRefusedNotChewedOn() {
        refused(PackProblem.MANIFEST_UNREADABLE, phrase("$row\nposition = 1${"0".repeat(200_000)}"))
    }
}
