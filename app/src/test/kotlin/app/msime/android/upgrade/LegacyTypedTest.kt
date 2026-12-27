package app.msime.android.upgrade

import android.content.Context
import app.msime.android.core.AssetInstaller
import app.msime.android.core.MsimeEngine
import app.msime.android.data.BundledDictionaries
import app.msime.android.data.EntryPage
import app.msime.android.data.SeedRepository
import app.msime.android.engine.enterMode
import app.msime.android.engine.switchSeed
import app.msime.android.keyboard.KeyAction
import app.msime.android.service.ServiceHarness
import app.msime.android.service.engineOrNull
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

private const val OFF = "00000000-0000-0000-0000-000000000001"

@RunWith(RobolectricTestRunner::class)
class LegacyTypedTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val old = LegacyFixture(
        appFiles = context.filesDir,
        preferences = context.getSharedPreferences("msime_settings", Context.MODE_PRIVATE)
    )

    private fun upgraded() {
        releasedDataTarget(context).use { old.run(it) }
    }

    private fun ServiceHarness.offered(mode: Char?, keys: String): List<String> {
        if (mode != null) check(service.engineOrNull!!.enterMode(mode)) { "mode $mode refused" }
        type(keys)
        return service.engineOrNull!!.candidates().map { it.text }
    }

    private fun table(id: String, vararg rows: Pair<String, String>) {
        val body = rows.joinToString("") { (key, text) -> "\n[[phrases]]\nkey = \"$key\"\ntext = $text\n" }
        old.write(
            "plugins/phrase_table/$id/plugin.toml",
            "schema_version = 1\nkind = \"phrase_table\"\nid = \"$id\"\n" +
                "name = \"我的短语表\"\nversion = \"1.0.0\"\nlicense = \"NOASSERTION\"\n$body"
        )
    }

    @Test
    fun aWordTheUserLearnedStillComesFirstAfterTheUpgrade() {
        old.lexicon(tables = mapOf("tbl_2_s" to listOf("shi'jie" to "时节", "shi'jie" to "世界")))
        old.journal { operation("pinyin", "shi'jie", "时节", weight = 90_000, updatedAt = 5) }

        upgraded()
        val keyboard = ServiceHarness()
        keyboard.type("shijie")
        keyboard.press(KeyAction.Space)

        assertEquals("时节", keyboard.screen)
    }

    @Test
    fun twoPickedWordsAndACoinedOneKeepTheOrderTheUserHad() {
        old.lexicon(tables = mapOf("tbl_2_s" to listOf("shi'jie" to "诗戒", "shi'jie" to "时节", "shi'jie" to "世界")))
        old.journal {
            operation("pinyin", "shi'jie", "诗戒", userInserted = 1, updatedAt = 5)
            operation("pinyin", "shi'jie", "时节", updatedAt = 5)
            operation("pinyin", "shi'jie", "世界", updatedAt = 5)
        }

        upgraded()

        assertEquals(listOf("诗戒", "时节", "世界"), ServiceHarness().offered(null, "shijie").take(3))
    }

    @Test
    fun everyPhraseOfAnEnabledTableCanBeTypedAfterTheUpgrade() {
        table("my-0a1b2c3d", "dz" to "\"示例路 2 号\"", "dz" to "'反斜杠 \\ 原样'", "yx" to "\"\\\"引号\\\"\"")
        table("my-1b2c3d4e", "dz" to "\"第二个包\"")
        old.preferences("""{"plugins":{"phrase_tables":["my-0a1b2c3d","my-1b2c3d4e"]}}""")
        old.journal { operation("quick", "dz", "日志库里的地址", weight = 10, updatedAt = 3) }

        upgraded()

        assertEquals(
            listOf("日志库里的地址", "示例路 2 号", "反斜杠 \\ 原样", "第二个包"),
            ServiceHarness().offered('K', "dz")
        )
        assertEquals(listOf("\"引号\""), ServiceHarness().offered('K', "yx"))
    }

    @Test
    fun aDisabledTableStaysOutUntilTheUserAddsIt() {
        table("my-0a1b2c3d", "dz" to "\"停用的地址\"")
        old.preferences("{}")

        upgraded()

        assertFalse("停用的地址" in ServiceHarness().offered('K', "dz"))
        assertTrue("disabled_phrases:1" in old.upgrade().unsupported())

        releasedDataTarget(context).use { assertTrue(old.upgrade().bringDisabledPhrases(it)) }

        assertEquals(listOf("停用的地址"), ServiceHarness().offered('K', "dz"))
        assertTrue(old.upgrade().unsupported().none { it.startsWith("disabled_phrases:") })
    }

    @Test
    fun aCoinedWubiWordTheTablesLackIsStillTypedWhileAnOrderingOnlyRowIsCounted() {
        old.preferences("""{"scheme":"wubi"}""")
        old.journal {
            operation("wubi", "qqqz", "我造的词组呀", userInserted = 1, updatedAt = 5)
            operation("wubi", "qqqy", "只调过次序呀", updatedAt = 5)
        }

        upgraded()

        assertEquals(listOf("我造的词组呀"), ServiceHarness().offered(null, "qqqz"))
        assertFalse("只调过次序呀" in ServiceHarness().offered(null, "qqqy"))
        assertTrue("words_unranked:1" in old.upgrade().unsupported())
    }

    private fun dictionary(id: String, enabled: Boolean, vararg words: Pair<String, String>) {
        val entries = words.joinToString(",") { (key, value) ->
            """{"kind":"pinyin","key":"$key","value":"$value","weight":10000}"""
        }
        old.write("DictionaryCollections/$id.json", """{"id":"$id","kind":"pinyin","entries":[$entries]}""")
    }

    private fun dictionaries(vararg enabled: Pair<String, Boolean>) {
        val listed = enabled.joinToString(",") { (id, on) ->
            """{"id":"$id","name":"$id","kind":"pinyin","source":{"type":"import","format":"tsv"},""" +
                """"enabled":$on,"entry_count":1}"""
        }
        old.write("DictionaryCollections/index.json", """{"version":1,"collections":[$listed]}""")
    }

    private fun switchedOffInTheJournal(key: String, value: String) =
        old.journal { operation("pinyin", key, value, operation = "delete", weight = 0, userInserted = 1) }

    @Test
    fun aBundledWordThatASwitchedOffDictionaryAlsoHeldIsStillTyped() {
        dictionary(OFF, false, "ni'hao" to "你好")
        dictionaries(OFF to false)
        switchedOffInTheJournal("ni'hao", "你好")

        upgraded()

        assertEquals("你好", ServiceHarness().offered(null, "nihao").first())
    }

    @Test
    fun aSwitchedOffDictionaryArrivesAsASourceThatIsOffAndTypesOnceSwitchedOn() {
        dictionary(OFF, false, "ni'hao" to "拟豪")
        dictionaries(OFF to false)
        switchedOffInTheJournal("ni'hao", "拟豪")

        upgraded()

        val engine = MsimeEngine()
        BundledDictionaries.open(engine, context)
        val source = SeedRepository(engine).sources().single()
        val held = SeedRepository(engine).entries(source).page("", 0, 10) as EntryPage.Found
        assertEquals(listOf(OFF, false, 1), listOf(source.name, source.on, held.total))
        assertFalse("拟豪" in ServiceHarness().offered(null, "nihao"))
        assertTrue(engine.switchSeed(source.id, true))
        engine.close()
        assertTrue("拟豪" in ServiceHarness().offered(null, "nihao"))
    }

    private fun fullBackup(): ByteArray {
        val rows = listOf(
            """{"type":"header","format":"msime-dictionary-snapshot","version":1}""",
            overlay("pinyin", "ni'hao", "泥嚎"),
            overlay("quick", "dz", "示例路 2 号")
        ).joinToString("") { it + "\n" }.toByteArray()
        val footer = """{"type":"footer","records":3,"sha256":"${sha(rows)}"}""" + "\n"
        val entries = linkedMapOf(
            "preferences.json" to """{"format":"p","version":1,"preferences":{"scheme":"quanpin"}}""".toByteArray(),
            "android-local.json" to "{}".toByteArray(),
            "dictionary.ndjson" to rows + footer.toByteArray(),
            "phrases.json" to """{"phrases":["稍后回复"]}""".toByteArray()
        )
        return zipped(entries, """"app_version":"0.11.0","edition":"full",""")
    }

    private fun zipped(files: LinkedHashMap<String, ByteArray>, described: String = ""): ByteArray {
        val checksums = files.entries.joinToString(",") { "\"${it.key}\":\"${sha(it.value)}\"" }
        files["manifest.json"] = (
            """{"format":"msime-android-backup","version":1,$described""" +
                """"checksums":{$checksums}}"""
            ).toByteArray()
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            files.forEach { (name, content) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(content)
                zip.closeEntry()
            }
        }
        return output.toByteArray()
    }

    private fun overlay(kind: String, code: String, word: String) =
        """{"type":"overlay","deleted":false,"data":{"kind":"$kind","code":"$code","word":"$word",""" +
            """"weight":10,"user_inserted":true,"updated_at":5}}"""

    private fun sha(bytes: ByteArray) =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    @Test
    fun aFullBackupImportedTwiceOffersEachOfItsWordsOnce() {
        repeat(2) {
            releasedDataTarget(context).use {
                assertEquals(ImportResult.IMPORTED, old.upgrade().importExport(fullBackup(), it))
            }

            assertEquals(1, ServiceHarness().offered(null, "nihao").count { it == "泥嚎" })
            assertEquals(listOf("示例路 2 号"), ServiceHarness().offered('K', "dz"))
            assertEquals(listOf("稍后回复"), ServiceHarness().offered('K', "cy"))
        }
    }

    private fun backupWithPin(preferences: String, context: String, word: String): ByteArray {
        val rows = listOf(
            """{"type":"header","format":"msime-dictionary-snapshot","version":1}""",
            """{"type":"position","data":{"context":"$context","code":"$context","word":"$word","position":1}}"""
        ).joinToString("") { it + "\n" }.toByteArray()
        val footer = """{"type":"footer","records":2,"sha256":"${sha(rows)}"}""" + "\n"
        return zipped(
            linkedMapOf(
                "preferences.json" to
                    """{"format":"p","version":1,"preferences":$preferences}""".toByteArray(),
                "android-local.json" to "{}".toByteArray(),
                "dictionary.ndjson" to rows + footer.toByteArray()
            )
        )
    }

    private fun pinnedFromABackup(scheme: Int, preferences: String, keys: String, context: String) {
        old.settings.edit().putInt("chinese_scheme", scheme).commit()
        val before = ServiceHarness().offered(null, keys)
        val word = before[1]

        releasedDataTarget(this.context).use {
            assertEquals(
                ImportResult.IMPORTED,
                old.upgrade().importExport(backupWithPin(preferences, context, word), it)
            )
        }

        assertEquals("$before", word, ServiceHarness().offered(null, keys).first())
    }

    @Test
    fun aWubiPinFromABackupPutsTheWordFirstForItsCode() = pinnedFromABackup(2, """{"scheme":"wubi"}""", "yyyy", "yyyy")

    @Test
    fun aPinFromADoublePinyinUsersBackupPutsTheWordFirstForTheKeys() = pinnedFromABackup(
        1,
        """{"scheme":"shuangpin","shuangpin_profile":"xiaohe"}""",
        "gsui",
        "gong'shi"
    )

    @Test
    fun nothingTypedWhileAnIncognitoUsersDataComesOverIsStored() = assertFalse(typedDuringUpgrade(incognito = true))

    @Test
    fun theSameTypingIsStoredWhenIncognitoWasOff() = assertTrue(typedDuringUpgrade(incognito = false))

    private fun typedDuringUpgrade(incognito: Boolean): Boolean {
        old.android("""{"platform.android.incognito":$incognito}""")
        old.journal { operation("pinyin", "shui'shan", "水杉", userInserted = 1, updatedAt = 5) }
        val upgrade = old.upgrade()
        upgrade.importSettings()

        val keyboard = ServiceHarness()
        val before = userData()
        keyboard.type("shijie")
        val chosen = keyboard.service.engineOrNull!!.candidates().indexOfFirst { it.text == "师姐" }
        keyboard.input.select(chosen)
        assertEquals("师姐", keyboard.screen)
        releasedDataTarget(context).use { upgrade.apply(upgrade.prepare(), it) }
        keyboard.stop()
        val after = userData()

        assertTrue("水杉" in after)
        return "师姐" in after && "师姐" !in before
    }

    private fun userData(): String = AssetInstaller.userDataDir(context).walk().filter { it.isFile }
        .joinToString("") { it.readText() }

    @Test
    fun aDamagedTableIsNamedAndTheOthersStillCome() {
        table("my-0a1b2c3d", "dz" to "\"好的那一包\"")
        old.write("plugins/phrase_table/my-9/plugin.toml", "schema_version = \n[[phrases]\n")
        old.preferences("""{"plugins":{"phrase_tables":["my-0a1b2c3d","my-9"]}}""")

        upgraded()

        assertEquals(listOf("好的那一包"), ServiceHarness().offered('K', "dz"))
        assertTrue("broken_phrase_table:1" in old.upgrade().unsupported())
        assertTrue(old.upgrade().unsupported().none { it.startsWith("plugins:") })
    }
}
