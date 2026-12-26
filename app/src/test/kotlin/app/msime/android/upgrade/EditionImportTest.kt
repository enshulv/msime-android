package app.msime.android.upgrade

import app.msime.android.settings.SettingKeys
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class EditionImportTest {
    private val old = LegacyFixture()
    private val target = RecordingTarget()

    @After
    fun tearDown() = old.delete()

    private fun sha(bytes: ByteArray) =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun overlay(kind: String, code: String, word: String) =
        """{"type":"overlay","deleted":false,"data":{"kind":"$kind","code":"$code","word":"$word",""" +
            """"weight":10,"user_inserted":true,"updated_at":5}}"""

    private fun backup(
        edition: String? = null,
        settings: String? = """{}""",
        preferences: String? = null,
        rows: List<String> = emptyList(),
        phrases: List<String> = emptyList()
    ): ByteArray {
        val body = (listOf("""{"type":"header","format":"msime-dictionary-snapshot","version":1}""") + rows)
            .joinToString("") { it + "\n" }.toByteArray()
        val footer = """{"type":"footer","records":${rows.size + 1},"sha256":"${sha(body)}"}""" + "\n"
        val entries = linkedMapOf(
            "manifest.json" to (
                """{"format":"msime-android-backup","version":1""" +
                    (edition?.let { ""","edition":"$it"""" } ?: "") + "}"
                ),
            "dictionary.ndjson" to (body + footer.toByteArray()).decodeToString(),
            "phrases.json" to """{"phrases":[${phrases.joinToString(",") { "\"$it\"" }}]}"""
        )
        settings?.let { entries["settings.json"] = """{"settings":$it}""" }
        preferences?.let { entries["preferences.json"] = """{"format":"p","version":1,"preferences":$it}""" }
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            entries.forEach { (name, content) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray())
                zip.closeEntry()
            }
        }
        return output.toByteArray()
    }

    private fun import(bytes: ByteArray) = old.upgrade().importExport(bytes, target)

    private fun notes() = old.upgrade().unsupported()

    @Test
    fun anOlderBackupWritesOnlyTheSettingsItCarries() {
        val settings = """{"input.schema":"shuangpin","input.shuangpin_schema":"ziranma","input.learning":false,
            "input.character_set":"traditional","platform.android.sound_enabled":false,
            "platform.android.one_handed":"left"}"""

        assertEquals(ImportResult.IMPORTED, import(backup(settings = settings)))

        assertEquals(
            mapOf<String, Any>(
                "chinese_scheme" to 1,
                "shuangpin_scheme" to 1,
                "opt_learning" to false,
                "opt_traditional" to true,
                "sound_mode" to 2,
                "android.one_handed" to "left",
                SettingKeys.UtilityClipboardHistory.STORAGE to false
            ),
            old.settings.all
        )
        assertTrue("backup:partial" in notes())
    }

    @Test
    fun everyOldKeyOfAnOlderBackupLandsOnItsSetting() {
        val settings = """{"input.wubi_schema":"wubi98","input.frequency_mode":"linear",
            "input.frequency_trigger_count":3,"input.frequency_linear_step":4,"input.chinese_punctuation":false,
            "input.smart_punctuation":false,"input.paired_punctuation":false,"input.wubi_code_hint":false,
            "input.wubi_auto_commit_unique":false,"input.wubi_fifth_code_top_commit":false,
            "platform.android.theme":"dark","platform.android.keyboard_layout":"nine_key",
            "platform.android.haptics_enabled":true,"platform.android.key_popup":false,
            "platform.android.space_cursor":false,"platform.android.swipe_down_symbols":false}"""

        import(backup(settings = settings))

        val written = old.settings.all - SettingKeys.UtilityClipboardHistory.STORAGE
        assertEquals(18, written.size)
        assertEquals(1, written["wubi_version"])
        assertEquals(false, written.values.contains("system"))
        assertEquals(8, written.values.count { it == false })
    }

    @Test
    fun aBackupWithPreferencesDoesNotReadTheSettingsEntry() {
        import(backup(settings = """{"input.schema":"japanese"}""", preferences = """{"scheme":"wubi"}"""))

        assertEquals(2, old.settings.all["chinese_scheme"])
        assertEquals(false, old.settings.all.containsKey("japanese_mode"))
        assertEquals(false, "backup:partial" in notes())
    }

    @Test
    fun aWubiEditionBackupSetsTheSchemeAndVersionAndKeepsItsWords() {
        val bytes = backup(
            edition = "wubi",
            settings = """{"input.wubi_schema":"wubi98"}""",
            rows = listOf(overlay("wubi98", "abcd", "自造"))
        )

        assertEquals(ImportResult.IMPORTED, import(bytes))

        assertEquals(2, old.settings.all["chinese_scheme"])
        assertEquals(1, old.settings.all["wubi_version"])
        assertEquals(listOf("entry\twubi98\tabcd\t自造\t10000000000\t0\tadded\t0"), target.records())
    }

    @Test
    fun aWubiEditionBackupWithoutAVersionIsEightySix() {
        import(backup(edition = "wubi"))

        assertEquals(2, old.settings.all["chinese_scheme"])
        assertEquals(0, old.settings.all["wubi_version"])
    }

    @Test
    fun aJapaneseEditionBackupTurnsJapaneseOnAndBringsPhrases() {
        assertEquals(ImportResult.IMPORTED, import(backup(edition = "japanese", phrases = listOf("一", "二"))))

        assertEquals(true, old.settings.all["japanese_mode"])
        assertEquals(false, old.settings.all.containsKey("chinese_scheme"))
        assertEquals(2, target.records().size)
        assertTrue("edition:japanese" in notes())
    }

    @Test
    fun aZhuyinEditionBackupSelectsZhuyin() {
        import(backup(edition = "zhuyin"))

        assertEquals(3, old.settings.all["chinese_scheme"])
    }

    @Test
    fun anEditionThisAppHasNoLanguageForKeepsTheSchemeAndImportsTheRest() {
        val bytes = backup(edition = "tibetan", settings = """{"input.schema":"quanpin"}""", phrases = listOf("好"))

        assertEquals(ImportResult.IMPORTED, import(bytes))

        assertEquals(false, old.settings.all.containsKey("chinese_scheme"))
        assertEquals(1, target.records().size)
        assertTrue("edition:tibetan" in notes())
    }

    @Test
    fun anUnknownEditionIsTreatedAsTheFullOne() {
        assertEquals(
            ImportResult.IMPORTED,
            import(backup(edition = "klingon", settings = """{"input.schema":"wubi"}"""))
        )

        assertEquals(2, old.settings.all["chinese_scheme"])
    }

    @Test
    fun rowsOfAnUnknownKindAreSkippedAndCounted() {
        val bytes = backup(
            rows = listOf(
                overlay("pinyin", "hao", "好"),
                overlay("cantonese", "hou", "好"),
                """{"type":"overlay","deleted":false,"data":{"kind":"tibetan"}}"""
            )
        )

        assertEquals(ImportResult.IMPORTED, import(bytes))

        assertEquals(listOf("entry\tpinyin\thao\t好\t10000000000\t0\tadded\t0"), target.records())
        assertTrue("skipped:2" in notes())
    }

    @Test
    fun theEditionReplacesASchemeThatWasNotMigrated() {
        old.settings.edit().putInt("chinese_scheme", 0).commit()

        import(backup(edition = "wubi"))

        assertEquals(2, old.settings.all["chinese_scheme"])
    }

    @Test
    fun theEditionLeavesAMigratedSchemeAlone() {
        old.preferences("""{"scheme":"shuangpin"}""")
        old.run()

        import(backup(edition = "japanese"))
        import(backup(edition = "wubi"))

        assertEquals(1, old.settings.all["chinese_scheme"])
        assertEquals(false, old.settings.all.containsKey("japanese_mode"))
    }
}
