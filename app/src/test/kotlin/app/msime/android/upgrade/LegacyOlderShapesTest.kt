package app.msime.android.upgrade

import android.content.Context
import app.msime.android.clipboard.ClipboardHistory
import app.msime.android.settings.SettingKeys
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class LegacyOlderShapesTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val old = LegacyFixture()
    private val target = RecordingTarget()

    private fun phrases(code: String): List<String> = target.records()
        .map { it.split('\t') }
        .filter { it[0] == "phrase" && it[1] == code }
        .map { it[2] }

    private fun common(vararg texts: String) = old.write(
        "CommonPhrases.json",
        """{"phrases":[${texts.joinToString(",") { """{"id":"1","text":"$it"}""" }}],"packs":[]}"""
    )

    @Test
    fun untouchedFactoryExamplesAreNotImportedAndTheUsersOwnCopiesAre() {
        common("好的，收到", "马上到", "马上到！", "示例路 2 号")
        old.write("CommonPhrases.seeded", "好的，收到\n")

        old.run(target)

        assertEquals(listOf("马上到", "马上到！", "示例路 2 号"), phrases("cyy"))
        assertTrue(old.upgrade().unsupported().none { it.startsWith("other_files:") })
    }

    @Test
    fun withoutTheSeedListEveryExactExampleCountsAsUntouched() {
        common("好的，收到", "马上到", "示例路 2 号")

        old.run(target)

        assertEquals(listOf("示例路 2 号"), phrases("cyy"))
    }

    private fun helpcodePack(id: String, data: String?) {
        old.write("plugins/helpcode/$id/plugin.toml", "schema_version = 1\n[helpcode]\ntable = 'table.txt'\n")
        if (data != null) old.write("plugins/helpcode/$id/table.txt", data)
    }

    @Test
    fun anImportedHelpcodePackIsCopiedAndStaysChosen() {
        helpcodePack("custom-ab", "水=sh\n")
        old.preferences("""{"plugins":{"helpcode_pack_quanpin":"custom-ab"}}""")

        old.run(target)

        assertEquals("水=sh\n", File(old.files, "helpcode/custom/custom-ab.txt").readText())
        assertEquals(
            "custom/custom-ab",
            old.settings.all[SettingKeys.HelpcodeQuanpinHelpcodeSchema.STORAGE]
        )
        assertTrue(old.upgrade().unsupported().none { it.startsWith("plugins:") || it.startsWith("other_files:") })
    }

    @Test
    fun aHelpcodePackWithoutItsTableIsReported() {
        helpcodePack("custom-ab", null)

        old.run(target)

        assertTrue("broken_helpcode_pack:1" in old.upgrade().unsupported())
    }

    private fun polisher(endpoint: String, model: String): Any? {
        val fixture = LegacyFixture()
        fixture.preferences(
            """{"voice_input":{"polish_provider":"volcengine","polish_endpoint":"$endpoint",""" +
                """"polish_model":"$model"}}"""
        )
        fixture.upgrade().importSettings()
        return fixture.settings.all[SettingKeys.VoiceInputPolishModel.STORAGE]
    }

    @Test
    fun aRetiredModelNameIsReplacedOnlyForTheVendorThatRetiredIt() {
        assertEquals("doubao-seed-2-0-mini-260428", polisher("", "doubao-seed-1.6-flash"))
        assertEquals(
            "doubao-seed-2-0-lite-260428",
            polisher("https://ark.cn-beijing.volces.com/api/v3", "doubao-seed-1.6")
        )
        assertEquals("doubao-seed-1.6", polisher("https://volces.com.example.test/v1", "doubao-seed-1.6"))
    }

    private fun symbolTables(android: String, preferences: String): List<String> {
        val fixture = LegacyFixture()
        fixture.android(android)
        fixture.preferences(preferences)
        fixture.run()
        return fixture.upgrade().unsupported().filter { it.startsWith("nine_key_symbols") }
    }

    @Test
    fun onlySymbolTablesTheUserChangedAreCounted() {
        val factory = """{"platform.android.nine_key_symbols":"， 。 ？",""" +
            """"platform.android.nine_key_digit_symbols":"+ - * / = % ( ) : @ ， 。 ？ ！"}"""

        assertEquals(emptyList<String>(), symbolTables(factory, """{"touch_nine_key_sidebar_symbols":[]}"""))
        assertEquals(
            listOf("nine_key_symbols:2"),
            symbolTables(
                """{"platform.android.nine_key_symbols":"～ @"}""",
                """{"touch_nine_key_digit_sidebar_symbols":["#"]}"""
            )
        )
    }

    private fun clipboard(text: String): List<ClipboardHistory.Entry> {
        assertEquals(ImportResult.IMPORTED, old.upgrade().importExport(text.toByteArray(), target))
        return ClipboardHistory(context).entryList()
    }

    @Test
    fun aClipboardExportWithoutRecordedTimesKeepsItsEntries() {
        val entries = clipboard(
            "水杉剪贴板历史，共 2 条\n\n========== 1 · 已置顶 ==========\n甲\n正文：乙\n\n========== 2 ==========\n丙\n"
        )

        assertEquals(listOf("甲\n正文：乙", "丙"), entries.map { it.text })
        assertEquals(listOf(true, false), entries.map { it.pinned })
    }

    private fun backup(version: String): ByteArray {
        val entries = mapOf(
            "manifest.json" to """{"format":"msime-android-backup","version":1,"app_version":"$version"}""",
            "settings.json" to """{"settings":{"platform.android.swipe_down_symbols":true}}"""
        )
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

    private fun swipeFrom(version: String): Any? {
        val fixture = LegacyFixture()
        assertEquals(ImportResult.IMPORTED, fixture.upgrade().importExport(backup(version), RecordingTarget()))
        return fixture.settings.all[SettingKeys.AndroidSwipeSymbolDirection.STORAGE]
    }

    @Test
    fun aBackupFromBeforeTheDirectionChangedKeepsSwipingDown() {
        assertEquals(1, swipeFrom("0.3.0"))
        assertEquals(1, swipeFrom("0.5.0-beta"))
        assertEquals(2, swipeFrom("0.5.1"))
        assertEquals(2, swipeFrom("0.10.0"))
    }

    private fun packed(entries: Map<String, ByteArray>): ByteArray {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            entries.forEach { (name, content) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(content)
                zip.closeEntry()
            }
        }
        return output.toByteArray()
    }

    private fun digest(bytes: ByteArray) =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun fullBackup(vararg extra: Pair<String, String>): ByteArray {
        val manifest = """{"format":"msime-android-backup","version":1,"app_version":"0.11.0"}"""
        val preferences = """{"format":"p","version":1,"preferences":{}}"""
        return packed(
            (mapOf("manifest.json" to manifest, "preferences.json" to preferences) + extra)
                .mapValues { it.value.toByteArray() }
        )
    }

    @Test
    fun aBackupRanksWordsOfOneReadingByWeightNotByTheirPlaceInTheFile() {
        fun overlay(word: String, weight: Int) =
            """{"type":"overlay","data":{"kind":"pinyin","code":"shi'jie","word":"$word","weight":$weight,""" +
                """"user_inserted":false,"updated_at":5}}"""
        val body = (
            """{"type":"header","format":"msime-dictionary-snapshot","version":1}""" + "\n" +
                overlay("诗戒", 10000) + "\n" + overlay("世界", 4908519) + "\n"
            ).toByteArray()
        val footer = """{"type":"footer","records":3,"sha256":"${digest(body)}"}""" + "\n"

        old.upgrade().importExport(fullBackup("dictionary.ndjson" to body.decodeToString() + footer), target)

        assertEquals(
            listOf("世界", "诗戒"),
            target.words.joinToString("").lines().filter { it.isNotEmpty() }.map { it.split('\t')[1] }
        )
    }

    @Test
    fun keyFeedbackTurnedOffStaysOffThroughAFullBackup() {
        val settings = """{"settings":{"platform.android.sound_enabled":false}}"""

        old.upgrade().importExport(fullBackup("settings.json" to settings), target)

        assertEquals(2, old.settings.all[SettingKeys.AndroidSoundMode.STORAGE])
        assertTrue(SettingKeys.AndroidHapticMode.STORAGE !in old.settings.all)
    }

    @Test
    fun unreadablePreferencesLeaveTheJournalPhrasesComingOver() {
        old.write("preferences.json", "{")
        old.write("plugins/phrase_table/my-1/plugin.toml", "schema_version = 1\nkind = 'phrase_table'\n")
        old.journal { operation("quick", "dz", "示例路 2 号", updatedAt = 5) }

        old.run(target)

        assertEquals(listOf("示例路 2 号"), phrases("dz"))
        assertTrue("broken_phrase_table:?" in old.upgrade().unsupported())
    }

    @Test
    fun anInstallWithNoReleasedDataStartsNoUpgradeWork() {
        var spawned = 0

        old.upgrade().importSettings()
        UpgradeRunner.start(context, old.upgrade(), spawn = { spawned++ })

        assertEquals(0, spawned)
        assertTrue(old.upgrade().prepare().isEmpty())
        assertEquals(emptyMap<String, Any?>(), old.settings.all)
        assertTrue(!old.files.exists() || old.files.walk().none { it.isFile })
    }
}
