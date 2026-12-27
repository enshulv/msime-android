/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.upgrade

import app.msime.android.settings.SettingKeys
import app.msime.android.skin.SkinLibrary
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

private const val SHUANGPIN = """{"scheme":"shuangpin","shuangpin_profile":"xiaohe","wubi_profile":"wubi86"}"""
private val UNREADABLE = mapOf(
    "empty" to "",
    "truncated" to """{"format_version":1,"preferences":{"wubi_profile":"wub""",
    "no format_version" to """{"preferences":{}}""",
    "no preferences" to """{"format_version":1}"""
)

@RunWith(RobolectricTestRunner::class)
class UnreadableOldSettingsTest {
    private val fixtures = ArrayList<LegacyFixture>()

    @After
    fun tearDown() = fixtures.forEach { it.delete() }

    private fun oldUser() = LegacyFixture().also { old ->
        fixtures += old
        old.lexicon(
            tables = mapOf(
                "wubi86" to listOf("wo" to "我", "ggtt" to "五"),
                "wubi98" to listOf("abcd" to "王"),
                "tbl_1_w" to listOf("wo" to "我")
            )
        )
        old.journal {
            operation("pinyin", "ni'hao", "泥嚎", userInserted = 1)
            execSQL(
                "CREATE TABLE fixed_candidate_positions(context_key TEXT,entry_key TEXT,value TEXT,position INTEGER)"
            )
            execSQL("INSERT INTO fixed_candidate_positions VALUES('abcd','abcd','王',1)")
            execSQL("INSERT INTO fixed_candidate_positions VALUES('ggtt','ggtt','五',1)")
            execSQL("INSERT INTO fixed_candidate_positions VALUES('ni''hao','ni''hao','你好',2)")
            execSQL("INSERT INTO fixed_candidate_positions VALUES('wo','wo','我',1)")
        }
        old.write(
            "plugins/phrase_table/mine/plugin.toml",
            "schema_version = 1\nkind = \"phrase_table\"\nid = \"mine\"\nname = \"我的短语表\"\n" +
                "[[phrases]]\nkey = \"dz\"\ntext = \"地址\"\n"
        )
    }

    private fun fixes(target: RecordingTarget) = target.records().filter { it.startsWith("fix\t") }.toSet()

    private fun owed(upgrade: LegacyUpgrade) = "shuangpin_copies_owed" in upgrade.unsupported()

    @Test
    fun wordsComeOverAndOnlyTheShuangpinCopiesWaitForSettingsThatCanBeRead() {
        for ((case, content) in UNREADABLE) {
            val old = oldUser()
            old.write("preferences.json", content)
            val first = RecordingTarget()

            val upgrade = old.run(first)

            assertTrue(case, first.records().contains("entry\tpinyin\tni'hao\t泥嚎\t10000000000\t0\tadded\t0"))
            assertEquals(
                case,
                setOf(
                    "fix\twubi98\tabcd\tabcd\t王\t1",
                    "fix\twubi\tggtt\tggtt\t五\t1",
                    "fix\twubi\two\two\t我\t1",
                    "fix\tpinyin\two\two\t我\t1",
                    "fix\tpinyin\tnihao\tni'hao\t你好\t2"
                ),
                fixes(first)
            )
            assertTrue(case, owed(upgrade))
            assertTrue(case, "old_settings_unreadable" in upgrade.unsupported())
            assertTrue(case, "disabled_phrases:1" in upgrade.unsupported())
            assertFalse(case, upgrade.unsupported().any { it.startsWith("theme") })
            assertEquals(case, listOf("我的短语表"), upgrade.disabledTableNames())

            old.preferences(SHUANGPIN)
            val failing = RecordingTarget(succeeds = false)
            assertTrue(case, owed(old.run(failing)))

            val second = RecordingTarget()
            val after = old.run(second)

            assertEquals(case, emptyList<String>(), second.words)
            assertTrue(case, second.records().contains("fix\tpinyin\tnihc\tni'hao\t你好\t2"))
            assertEquals(case, emptySet<String>(), fixes(second) - "fix\tpinyin\tnihc\tni'hao\t你好\t2")
            assertFalse(case, second.records().any { it.startsWith("entry\tpinyin\tni'hao") })
            assertFalse(case, owed(after))

            val third = RecordingTarget()
            old.run(third)
            assertFalse(case, third.records().any { it.contains("nihc") })
        }
    }

    @Test
    fun theSkinsComeWhileSettingsCannotBeReadAndTheChoiceFollowsWithThePins() {
        val old = oldUser()
        old.write("CustomSkins/library.json", """[{"id":"s1","name":"一","design":{},"updated_at":7}]""")
        old.write("preferences.json", "")

        val first = old.run()

        assertEquals(listOf("一"), SkinLibrary(File(old.files, SkinLibrary.DIRECTORY)).list().map { it.name })
        assertTrue(Category.SKIN_CHOICES in first.failures())
        assertFalse(Category.SKINS in first.failures())
        val listed = first.unsupported().map { it.substringBefore(':') }
        assertEquals(1, listed.count { it == "old_settings_unreadable" })
        assertEquals(emptyList<String>(), listed.filter { it in setOf("theme", "looks", "skins", "skins_skipped") })

        old.preferences("""{"scheme":"shuangpin","shuangpin_profile":"xiaohe","global_theme":"ink"}""")
        val target = RecordingTarget()
        val after = old.run(target)

        assertEquals("theme:ink", old.settings.all[SettingKeys.AndroidKeyboardSkinDark.STORAGE])
        assertFalse(Category.SKIN_CHOICES in after.failures())
        assertTrue(target.records().any { "\tnihc\t" in it })
        assertFalse(owed(after))
    }

    private fun unreadThenRead(): LegacyFixture = oldUser().also { old ->
        old.write("preferences.json", "")
        old.run()
        old.preferences(SHUANGPIN)
    }

    @Test
    fun tablesThatCouldNotBeSortedCanStillAllBeAddedOnceSettingsCanBeRead() {
        val old = oldUser()
        old.write("preferences.json", "")
        old.run()
        old.preferences("""{"plugins":{"phrase_tables":["mine"]}}""")
        val upgrade = old.run()
        val target = RecordingTarget()

        assertEquals(listOf("我的短语表"), upgrade.disabledTableNames())
        assertFalse("old_settings_unreadable" in upgrade.unsupported())
        assertTrue(upgrade.bringDisabledPhrases(target))
        assertTrue(target.records().toString(), target.records().any { "\tdz\t地址" in it })
        assertFalse(upgrade.unsupported().any { it.startsWith("disabled_phrases:") })
    }

    @Test
    fun copiesStayOwedWhenSettingsStopBeingReadableHalfway() {
        val old = unreadThenRead()
        old.run(RecordingTarget(succeeds = false))
        old.write("preferences.json", "")

        val meanwhile = old.run()

        assertTrue(owed(meanwhile))
        assertTrue(old.state.getBoolean("done_WORDS", false))
        old.preferences(SHUANGPIN)
        val target = RecordingTarget()
        assertFalse(owed(old.run(target)))
        assertTrue(target.records().any { "\tnihc\t" in it })
    }

    @Test
    fun copiesStayOwedWhenSettingsStopBeingReadableWithinOneLaunch() {
        val old = unreadThenRead()
        old.whenReleasedIsRead = { old.write("preferences.json", "") }

        val upgrade = old.run()

        assertTrue(owed(upgrade))
        assertTrue(old.state.contains("failed_WORDS"))
        old.whenReleasedIsRead = {}
        old.preferences(SHUANGPIN)
        val target = RecordingTarget()
        old.run(target)
        old.run(target)
        assertTrue(target.records().any { "\tnihc\t" in it })
        assertFalse(owed(old.upgrade()))
    }

    @Test
    fun tryingSkippedWordsAgainBringsAllWordsAndNotOnlyTheCopies() {
        for (again in listOf<(LegacyFixture) -> Long>(
            { old -> 1L.also { old.upgrade().retry() } },
            { 2L }
        )) {
            val old = unreadThenRead()
            old.run(RecordingTarget(succeeds = false))
            old.state.edit().putInt("skipped_WORDS:0", 200).commit()
            val build = again(old)
            val target = RecordingTarget()

            old.run(target, build)

            assertTrue(target.records().any { it.startsWith("entry\tpinyin\tni'hao\t") })
            assertTrue(target.records().any { "\tnihc\t" in it })
        }
    }

    @Test
    fun settingsThatCanBeReadBringWhatTheyAlwaysDid() {
        val old = oldUser()
        old.preferences(SHUANGPIN)
        val target = RecordingTarget()

        val upgrade = old.run(target)

        assertEquals(
            setOf(
                "fix\tpinyin\tabcd\tabcd\t王\t1",
                "fix\twubi\tggtt\tggtt\t五\t1",
                "fix\twubi\two\two\t我\t1",
                "fix\tpinyin\tnihao\tni'hao\t你好\t2",
                "fix\tpinyin\tnihc\tni'hao\t你好\t2"
            ),
            fixes(target)
        )
        assertFalse(owed(upgrade))
        assertFalse("old_settings_unreadable" in upgrade.unsupported())
    }
}
