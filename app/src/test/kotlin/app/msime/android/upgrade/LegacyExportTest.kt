package app.msime.android.upgrade

import android.content.Context
import app.msime.android.clipboard.ClipboardHistory
import app.msime.android.settings.SettingKeys
import app.msime.android.skin.SkinLibrary
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class LegacyExportTest {
    private val old = LegacyFixture()
    private val target = RecordingTarget()
    private val history = ClipboardHistory(RuntimeEnvironment.getApplication())

    @Before
    fun setUp() = history.clear()

    @After
    fun tearDown() = old.delete()

    private fun import(bytes: ByteArray) = old.upgrade().importExport(bytes, target)

    private fun sha(bytes: ByteArray) =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun dictionary(vararg rows: String): ByteArray {
        val body = (listOf("""{"type":"header","format":"msime-dictionary-snapshot","version":1}""") + rows)
            .joinToString("") { it + "\n" }.toByteArray()
        val footer = """{"type":"footer","records":${rows.size + 1},"sha256":"${sha(body)}"}""" + "\n"
        return body + footer.toByteArray()
    }

    private fun overlay(word: String, inserted: Boolean, deleted: Boolean = false, weight: Int = 10) =
        """{"type":"overlay","deleted":$deleted,"data":{"kind":"pinyin","code":"ni'hao","word":"$word",""" +
            """"weight":$weight,"user_inserted":$inserted,"updated_at":5}}"""

    private fun backup(
        format: String = "msime-android-backup",
        damage: Boolean = false,
        words: ByteArray = dictionary(overlay("泥嚎", true), overlay("泥蒿", false, deleted = true)),
        skins: String? = null,
        preferences: String? = """{"scheme":"wubi","learning":false}""",
        settings: String? = null
    ): ByteArray {
        val entries = linkedMapOf(
            "android-local.json" to """{"platform.android.one_handed":"left"}""".toByteArray(),
            "dictionary.ndjson" to words,
            "phrases.json" to """{"phrases":["稍后回复"]}""".toByteArray()
        )
        preferences?.let {
            entries["preferences.json"] = """{"format":"p","version":1,"preferences":$it}""".toByteArray()
        }
        settings?.let { entries["settings.json"] = """{"settings":$it}""".toByteArray() }
        skins?.let { entries["skins.json"] = it.toByteArray() }
        val checksums = entries.entries.joinToString(",") { "\"${it.key}\":\"${sha(it.value)}\"" }
        if (damage) {
            entries["dictionary.ndjson"] =
                words.copyOf().also { it[it.size / 2] = (it[it.size / 2] + 1).toByte() }
        }
        entries["manifest.json"] = """{"format":"$format","version":1,"checksums":{$checksums}}""".toByteArray()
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

    @Test
    fun aConfigurationBackupBringsSettingsWordsAndPhrases() {
        assertEquals(ImportResult.IMPORTED, import(backup()))

        assertEquals(2, old.settings.all["chinese_scheme"])
        assertEquals("left", old.settings.all["android.one_handed"])
        assertEquals(false, old.settings.all["opt_learning"])
        assertEquals(false, old.settings.all[SettingKeys.UtilityClipboardHistory.STORAGE])
        assertEquals(false, old.settings.all.containsKey("sound_mode"))
        assertEquals(false, old.settings.all.containsKey("voice_input.asr_provider"))
        assertEquals(listOf("ni'hao\t泥嚎\t10000000\n"), target.words)
        assertEquals(
            setOf(
                "delete\tpinyin\tni'hao\t泥蒿\t5",
                "entry\tpinyin\tni'hao\t泥嚎\t10000000000\t0\tadded\t0",
                "phrase\tcyy\t稍后回复\t10\t0"
            ),
            target.records().toSet()
        )
    }

    private fun position(context: String, word: String, place: Int = 1, code: String = context) =
        """{"type":"position","data":{"context":"$context","code":"$code","word":"$word","position":$place}}"""

    private fun fixes(preferences: String, vararg rows: String): Set<String> {
        assertEquals(ImportResult.IMPORTED, import(backup(words = dictionary(*rows), preferences = preferences)))
        return target.records().filter { it.startsWith("fix\t") }.toSet()
    }

    @Test
    fun aPinnedWubiWordOfTheBackupIsPinnedInTheVersionInUse() {
        target.codeTable += Triple("wubi98", "ggtt", "五")

        val written = fixes("""{"scheme":"wubi","wubi_profile":"wubi98"}""", position("ggtt", "五"))

        assertEquals(setOf("fix\twubi98\tggtt\tggtt\t五\t1"), written)
    }

    @Test
    fun aPinnedWubiWordTheUserCoinedCountsAsInTheTable() {
        val coined = """{"type":"overlay","deleted":false,"data":{"kind":"wubi","code":"qqqz","word":"自造",""" +
            """"weight":10,"user_inserted":true,"updated_at":5}}"""

        val written = fixes("""{"scheme":"wubi"}""", coined, position("qqqz", "自造", 2))

        assertEquals(setOf("fix\twubi\tqqqz\tqqqz\t自造\t2"), written)
    }

    @Test
    fun aDoublePinyinUsersPinIsAlsoWrittenForTheKeysTyped() {
        val written = fixes(
            """{"scheme":"shuangpin","shuangpin_profile":"xiaohe"}""",
            position("gong'shi", "工时", 2)
        )

        assertEquals(
            setOf("fix\tpinyin\tgongshi\tgong'shi\t工时\t2", "fix\tpinyin\tgsui\tgong'shi\t工时\t2"),
            written
        )
    }

    private fun olderBackup(settings: String, vararg rows: String) {
        val bytes = backup(words = dictionary(*rows), preferences = null, settings = settings)
        assertEquals(ImportResult.IMPORTED, import(bytes))
    }

    @Test
    fun anOlderBackupThatNamesNoWubiVersionPinsEveryTableThatHasTheWord() {
        target.codeTable += Triple("wubi", "ggtt", "五")
        target.codeTable += Triple("wubi98", "ggtt", "五")

        olderBackup("""{"input.schema":"wubi"}""", position("ggtt", "五"))

        assertEquals(
            setOf("fix\twubi\tggtt\tggtt\t五\t1", "fix\twubi98\tggtt\tggtt\t五\t1"),
            target.records().filter { it.startsWith("fix\t") }.toSet()
        )
    }

    @Test
    fun anOlderDoublePinyinBackupWithoutItsSchemeSaysThePinWasNotRespelled() {
        val upgrade = old.upgrade()
        val bytes = backup(
            words = dictionary(position("gong'shi", "工时", 2)),
            preferences = null,
            settings = """{"input.schema":"shuangpin"}"""
        )

        assertEquals(ImportResult.IMPORTED, upgrade.importExport(bytes, target))

        assertEquals(
            listOf("fix\tpinyin\tgongshi\tgong'shi\t工时\t2"),
            target.records().filter { it.startsWith("fix\t") }
        )
        assertTrue("positions_unconverted:1" in upgrade.unsupported())
    }

    private fun library() = SkinLibrary(File(old.files, "keyboard_skins"))

    private fun skinBackup() = backup(
        skins = """[{"id":"a","name":"甲","design":{"accent":1}},{"id":"b","name":"乙","design":{}},{"id":"c"}]""",
        preferences = """{"global_theme":"custom","custom_theme":{"keyboard":{"accent":3}},""" +
            """"android_keyboard_skin_light":"design:a"}"""
    )

    @Test
    fun theSkinsOfABackupComeIntoTheLibraryWithTheChoices() {
        val upgrade = old.upgrade()

        assertEquals(ImportResult.IMPORTED, upgrade.importExport(skinBackup(), target))

        assertEquals(listOf("甲", "乙", "旧版当前皮肤"), library().list().map { it.name })
        assertEquals("design:a", old.settings.all[SettingKeys.AndroidKeyboardSkinLight.STORAGE])
        assertEquals(
            "design:${library().list().last().id}",
            old.settings.all[SettingKeys.AndroidKeyboardSkinDark.STORAGE]
        )
        assertTrue("backup_skins:1" in upgrade.unsupported())
        assertTrue("backup_skins_brought:2" in upgrade.notices())
    }

    @Test
    fun importingTheSameBackupAgainAddsNoSkin() {
        import(skinBackup())
        import(skinBackup())

        assertEquals(3, library().list().size)
    }

    @Test
    fun anUnreadableSkinListIsSaidAndTheRestOfTheBackupStillComes() {
        val upgrade = old.upgrade()

        assertEquals(ImportResult.IMPORTED, upgrade.importExport(backup(skins = "{"), target))

        assertTrue("backup_skins:?" in upgrade.unsupported())
        assertEquals("left", old.settings.all["android.one_handed"])
    }

    @Test
    fun aSwitchTheUserAlreadySetIsNotTurnedOffByTheBackup() {
        old.settings.edit().putBoolean(SettingKeys.UtilityClipboardHistory.STORAGE, true).commit()

        import(backup())

        assertEquals(true, old.settings.all[SettingKeys.UtilityClipboardHistory.STORAGE])
    }

    @Test
    fun aDamagedBackupChangesNothing() {
        assertEquals(ImportResult.DAMAGED, import(backup(damage = true)))

        assertEquals(emptyMap<String, Any?>(), old.settings.all)
        assertEquals(emptyList<String>(), target.words + target.snapshots)
    }

    @Test
    fun aDictionaryWithAWrongLineCountIsRejected() {
        val words = dictionary(overlay("泥嚎", true))
        val shortened = words.decodeToString().replace("\"records\":2", "\"records\":3").toByteArray()

        assertEquals(ImportResult.DAMAGED, import(backup(words = shortened)))
        assertEquals(emptyMap<String, Any?>(), old.settings.all)
    }

    @Test
    fun anotherApplicationsBackupIsNotRecognised() {
        assertEquals(ImportResult.NOT_RECOGNIZED, import(backup(format = "other")))
        assertEquals(ImportResult.NOT_RECOGNIZED, import("随便一段文字".toByteArray()))
    }

    @Test
    fun theWordListExportReadsWordThenReading() {
        assertEquals(ImportResult.IMPORTED, import("\uFEFF水杉\tshui'shan\t10000\n".toByteArray()))

        assertEquals(listOf("entry\tpinyin\tshui'shan\t水杉\t10000000000\t0\tadded\t0"), target.records())
    }

    @Test
    fun theClipboardExportKeepsPinsAndMultilineText() {
        val text = """
            水杉剪贴板历史，共 2 条
            官网：x

            ========== 1 · 已置顶 ==========
            记录时间：2026年10月1日 星期四 08:30
            来源 App：系统未提供
            正文：
            示例

            第二行

            ========== 2 ==========
            记录时间：时间未知
            正文：
            另一条
        """.trimIndent() + "\n"

        assertEquals(ImportResult.IMPORTED, import(text.toByteArray()))

        assertEquals(listOf("示例\n\n第二行", "另一条"), history.entries())
        assertEquals(listOf(true, false), history.entryList().map { it.pinned })
    }

    @Test
    @Config(qualifiers = "en-rUS")
    fun theClipboardExportOfTheOldVersionReadsWithTheAppInEnglish() = theClipboardExportKeepsPinsAndMultilineText()

    @Test
    fun aRefusedWordImportIsReported() {
        val refusing = RecordingTarget(succeeds = false)

        assertEquals(ImportResult.FAILED, old.upgrade().importExport(backup(), refusing))
    }
}
