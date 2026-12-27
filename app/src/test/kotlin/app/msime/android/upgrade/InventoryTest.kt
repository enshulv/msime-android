/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.upgrade

import app.msime.android.data.custom.shuangpinLayouts
import app.msime.android.settings.SettingKeys
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

private const val LAYOUT = """"shuangpin_custom_profile":{
    "initials":{"zh":"v","ch":"i","sh":"u"},
    "finals":{"a":"a","o":"o","e":"e","i":"i","u":"u","v":"v","ai":"d","ei":"w","ui":"v","ao":"c","ou":"z",
    "iu":"q","ie":"p","ue":"t","ve":"t","an":"j","en":"f","in":"b","un":"y","ang":"h","eng":"g","ing":"k",
    "ong":"s","ia":"x","iao":"n","ian":"m","iang":"l","iong":"s","ua":"x","uo":"o","uai":"k","uan":"r","uang":"l"},
    "zero_initials":{"a":"aa","ai":"ai","an":"an","ang":"ah","ao":"ao","e":"ee","ei":"ei","en":"en",
    "eng":"eg","er":"er","o":"oo","ou":"ou"}}"""

@RunWith(RobolectricTestRunner::class)
class InventoryTest {
    private val old = LegacyFixture()

    @After
    fun tearDown() = old.delete()

    private fun put(path: String, content: String = "x") = File(old.files, path).apply {
        parentFile?.mkdirs()
        writeText(content)
    }

    private fun state(path: String, content: String = "x") = put("bootstrap/state/$path", content)

    private fun listed(): Set<String> = old.run().unsupported()

    @Test
    fun cachesAndCarriedFilesAreNotReported() {
        old.preferences("{}")
        listOf(
            "runtime-options.json",
            "bootstrap/bootstrap.lock",
            "bootstrap/offline-glosses/en.db",
            "bootstrap/language-dictionaries/ja",
            "bootstrap/wordbooks/cet4.json",
            "bootstrap/resources/helpcodes/ziranma.txt",
            "bootstrap/resources/helpcodes/custom/a.txt",
            "sound-packs/default/a.ogg",
            "diagnostics/log",
            "telemetry/a",
            "debug/a",
            "notices/a",
            "voice-handoff/a",
            "keyboard-skin-hint.json",
            "somebody-elses-file",
            "userdata/journal"
        ).forEach { put(it) }
        listOf(
            "dictionaries/g/msime-pinyin.db",
            "user/dictionaries/g/msime-pinyin.db",
            "dictionary-updates/a",
            "resource-packs/a",
            "dictionary-snapshot-staging/a",
            "community-skins.json",
            "notices.json",
            "update-check.json",
            "telemetry-queue.json",
            "telemetry-crashes/a",
            "typing-statistics-upload.json",
            "KeyboardSkinTrial.json",
            "cloud-sync/a",
            "dictionary-sync-state",
            "settings-sync-state",
            "settings-sync-schedule",
            "settings-sync-pending",
            "cloud-clipboard-push-state",
            "user/user-words-state.json",
            "user/translation-glosses.db",
            "user/a.lock",
            ".msime-tmp",
            "a.tmp",
            "a.pending",
            "a.incoming/b",
            "a.staging",
            "a.removing/b",
            "user/msime_user.db-shm"
        ).forEach { state(it) }

        assertEquals(emptySet<String>(), listed())
    }

    @Test
    fun theThemeTheOldAppWroteByItselfIsNotALoss() {
        old.preferences("""{"global_theme":"system","custom_theme":{}}""")
        old.android("""{"general.app_theme":"siji"}""")
        old.released["msime_home_v1"] = mapOf("app_mode" to "x", "app_theme_season" to 1)

        assertEquals(emptySet<String>(), listed())
    }

    @Test
    fun aChosenAppColourIsALoss() {
        old.preferences("{}")
        old.android("""{"general.app_theme":"sakura"}""")

        assertEquals(setOf("looks"), listed())
    }

    @Test
    fun everyKindThatStaysBehindIsCounted() {
        state("vocabulary-wordbooks/index.json", "{}")
        state("vocabulary-wordbooks/one.json", "{}")
        state("vocabulary-wordbooks/two.json", "{}")
        state("vocabulary-progress.json", """{"cards":{"one":{"a":{},"b":{}},"two":{"c":{}}}}""")
        state(
            "CustomSkins/library.json",
            """[{"id":"a","name":"一","design":{}},{"id":"b","name":"二","design":{}}]"""
        )
        state("skins/night/skin.toml")
        put("CommunityLibrary.json", """[{"id":"1","kind":"reply"},{"id":"2","kind":"skin"}]""")
        state("plugins/theme/a/plugin.toml")
        state("plugins/mentions.json", """{"format_version":1,"entries":[{},{},{}]}""")
        state("WorldClock.json", "[]")
        state("pending-learning-merge-1.ndjson")
        state("pending-habits-merge.ndjson")
        state("dictionary-snapshots/request.json")
        state("user/msime_user.db.corrupt-1")
        state("user/.msime_user.db.backup.1")
        state("preferences.json.corrupt-1")
        put("MSIME/clipboard_history.json.categories.json", """["a","b"]""")
        put("clipboard-visitor/MSIME/clipboard_history.json", """[{"text":"a"},{"text":"b"}]""")
        put("voice-models/small/model.bin")
        state("never-heard-of-it")
        put("MSIME/unknown")
        put("voice-models/loose")
        old.preferences(
            """{"custom_translation":{"api_key":"sk-inventory-secret"},
            "nine_key_shuangpin_custom_profile":{"keys":{"2":"a"}},
            "custom_theme":{"candidate_skin":"sakura"}}"""
        )
        old.journal {
            execSQL("CREATE TABLE pick_transitions(a TEXT)")
            execSQL("CREATE TABLE personal_bigram(a TEXT)")
            execSQL("CREATE TABLE pinyin_typo_counts(a TEXT)")
            execSQL("CREATE TABLE shuangpin_autocorrect_suppressions(a TEXT)")
            execSQL("INSERT INTO pick_transitions VALUES('x')")
            execSQL("INSERT INTO personal_bigram VALUES('x')")
            execSQL("INSERT INTO pinyin_typo_counts VALUES('x')")
            execSQL("INSERT INTO shuangpin_autocorrect_suppressions VALUES('x')")
        }
        old.released["msime_account_session_v2"] = mapOf("session" to "x")
        old.released["android-clipboard-mode"] = mapOf("visitor" to true)
        old.released["statistics-authentication"] = mapOf("enabled" to true)

        val listed = listed()

        assertEquals(
            setOf(
                "wordbooks:2", "progress:3", "imported_skins:1", "replies:1", "plugins:1", "mentions:3",
                "clocks", "habits:2", "typo:2", "pending_restore:2", "snapshot_requests", "corrupt_backup:3",
                "clipboard_categories:2", "guest_clipboard:2", "voice_models:1", "other_files:3",
                "custom_translation:1", "nine_key_custom", "looks", "account", "guest_mode", "statistics_auth"
            ),
            listed
        )
        assertFalse(old.state.all.toString().contains("sk-inventory-secret"))
    }

    @Test
    fun aKeyForAServiceThisAppDoesNotKnowIsNamedButNeverShown() {
        old.preferences(
            """{"voice_input":{"asr_tokens":{"mystery":"sk-one"}},
            "ai_assistant":{"tokens":{"somewhere":"sk-two"}},
            "cloud_candidate_provider":{"name":"x","api_key":"sk-three"}}"""
        )

        val listed = listed()

        assertTrue("service_key:mystery、somewhere、cloud_candidate_provider" in listed)
        assertFalse(old.state.all.toString().contains("sk-"))
    }

    @Test
    fun aFileThatCannotBeReadIsStillListedWithoutACount() {
        state("vocabulary-progress.json", "{broken")
        state("CustomSkins/library.json", "{broken")

        assertEquals(setOf("progress:?", "broken_file:CustomSkins/library.json"), listed())
    }

    @Test
    fun statisticsThatStartOverAreNamed() {
        state(
            "typing-statistics.json",
            """{"days":{},"longestRun":12,"achievements":["a"],"selections":{},"dailyVoiceMs":{},
            "detail":{"sources":{"a":1}},"dailyKeys":{"2026-12-01":{"a":3}}}"""
        )

        assertEquals(setOf("statistics:sources,longestRun,achievements,dailyKeys"), listed())
    }

    @Test
    fun builtinWordsDroppedBeyondTheFirstTwentyAreCounted() {
        val words = (1..25).map { "gong'shi" to "词$it" }
        old.lexicon(tables = mapOf("tbl_2_g" to words))
        old.journal {
            operation("pinyin", "gong'shi", "词2")
            operation("pinyin", "gong'shi", "词23")
            operation("pinyin", "gong'shi", "词24")
        }

        assertEquals(setOf("ranked_far:2"), listed())
    }

    @Test
    fun aSavedCustomLayoutBecomesASchemeFile() {
        old.preferences("""{"scheme":"shuangpin","shuangpin_profile":"custom",$LAYOUT}""")

        val listed = listed()

        val layout = shuangpinLayouts(old.files).list().single()
        assertEquals("upgraded" to "旧版自定义双拼", layout.name to layout.displayName)
        assertEquals(emptyList<String>(), layout.errors)
        assertEquals("custom/upgraded", old.settings.getString(SettingKeys.AndroidShuangpinCustom.STORAGE, null))
        assertEquals(emptySet<String>(), listed)
    }

    @Test
    fun aCustomLayoutThatWasNotSelectedIsKeptButNotSelected() {
        old.preferences("""{"shuangpin_profile":"xiaohe",$LAYOUT}""")

        listed()

        assertTrue(File(old.files, "shuangpin/custom/upgraded.toml").isFile)
        assertFalse(old.settings.contains(SettingKeys.AndroidShuangpinCustom.STORAGE))
    }

    @Test
    fun anExistingSchemeFileOfThatNameIsNotOverwritten() {
        put("shuangpin/custom/upgraded.toml", "mine")
        old.preferences("""{$LAYOUT}""")

        listed()

        assertEquals("mine", File(old.files, "shuangpin/custom/upgraded.toml").readText())
    }

    @Test
    fun aCustomLayoutTheEngineRejectsIsKeptAndSaidToNeedEditing() {
        old.preferences(
            """{"shuangpin_profile":"custom",
            "shuangpin_custom_profile":{"initials":{"zh":"v"},"finals":{"a":"a"},"zero_initials":{}}}"""
        )

        val upgrade = old.run()

        assertTrue(File(old.files, "shuangpin/custom/upgraded.toml").isFile)
        assertEquals(setOf("layout_needs_editing"), upgrade.notices())
    }

    @Test
    fun anEmptyCustomLayoutWritesNothing() {
        old.preferences("""{"shuangpin_custom_profile":{"initials":{},"finals":{},"zero_initials":{}}}""")

        listed()

        assertFalse(File(old.files, "shuangpin").exists())
    }

    @Test
    fun theFirstConfiguredNetworkDiskIsFilledInWithSyncLeftOff() {
        old.preferences(
            """{"dictionary_sync_webdav":{"url":"","username":"","password":""},
            "settings_sync_webdav":{"url":"https://dav.example.com/s","username":"u","password":"pw-settings"},
            "cloud_clipboard_webdav":{"url":"https://other.example.com","username":"v","password":"pw-clip"}}"""
        )

        val upgrade = old.run()

        assertEquals("https://dav.example.com/s", old.settings.getString(SettingKeys.SyncWebdavUrl.STORAGE, null))
        assertEquals("u", old.settings.getString(SettingKeys.SyncWebdavUsername.STORAGE, null))
        assertEquals("webdav", old.settings.getString(SettingKeys.SyncBackend.STORAGE, null))
        assertFalse(old.settings.contains(SettingKeys.SyncEnabled.STORAGE))
        assertEquals(
            listOf(Triple("sync.webdav_password", "https://dav.example.com/s", "pw-settings")),
            old.saved
        )
        assertEquals(setOf("webdav_unused:1"), upgrade.unsupported())
        assertEquals(setOf("webdav_remote"), upgrade.notices())
        assertFalse(old.state.all.toString().contains("pw-"))
    }

    @Test
    fun anAddressAlreadyFilledInHereIsNotReplacedAndGetsNoOldPassword() {
        old.settings.edit().putString(SettingKeys.SyncWebdavUrl.STORAGE, "https://mine.example.com").commit()
        old.preferences(
            """{"dictionary_sync_webdav":{"url":"https://dav.example.com","username":"u","password":"pw-old"}}"""
        )

        val upgrade = old.run()

        assertEquals("https://mine.example.com", old.settings.getString(SettingKeys.SyncWebdavUrl.STORAGE, null))
        assertFalse(old.settings.contains(SettingKeys.SyncBackend.STORAGE))
        assertEquals(emptyList<Triple<String, String, String>>(), old.saved)
        assertEquals(setOf("webdav_unused:1"), upgrade.unsupported())
    }

    private fun positions(vararg rows: Pair<String, String>) = old.journal {
        execSQL("CREATE TABLE fixed_candidate_positions(context_key TEXT,entry_key TEXT,value TEXT,position INTEGER)")
        rows.forEach { (context, value) ->
            execSQL("INSERT INTO fixed_candidate_positions VALUES(?,?,?,1)", arrayOf<Any>(context, context, value))
        }
    }

    private fun readingsOf(target: RecordingTarget, value: String): Set<String> =
        target.records().map { it.split('\t') }.filter { it[0] == "fix" && value in it }.map { it[2] }.toSet()

    @Test
    fun aShuangpinUsersFixedPositionsAreAlsoWrittenByKeys() {
        old.preferences("""{"scheme":"wubi","last_chinese_scheme":"shuangpin","shuangpin_profile":"xiaohe"}""")
        positions("gong'shi" to "公式", "zhong'guo" to "中国", "ni'h" to "你好", "an" to "安", "ni'qq" to "无")
        val target = RecordingTarget()

        val upgrade = old.run(target)

        assertEquals(setOf("gongshi", "gsui"), readingsOf(target, "公式"))
        assertEquals(setOf("zhongguo", "vsgo"), readingsOf(target, "中国"))
        assertEquals(setOf("nih"), readingsOf(target, "你好"))
        assertEquals(setOf("an"), readingsOf(target, "安"))
        assertEquals(setOf("positions_unconverted:1"), upgrade.unsupported())
    }

    @Test
    fun aQuanpinUsersFixedPositionsStayAsTheyWere() {
        old.preferences("""{"scheme":"quanpin"}""")
        positions("gong'shi" to "公式")
        val target = RecordingTarget()

        old.run(target)

        assertEquals(setOf("gongshi"), readingsOf(target, "公式"))
    }
}
