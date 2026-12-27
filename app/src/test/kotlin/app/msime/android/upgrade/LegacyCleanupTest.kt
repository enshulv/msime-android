package app.msime.android.upgrade

import android.content.Context
import app.msime.android.packs.LegacyChoice
import app.msime.android.packs.PackKind
import app.msime.android.packs.PackStore
import app.msime.android.settings.upgradeRecords
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class LegacyCleanupTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val old = LegacyFixture()

    @Before
    fun setUp() = record(Category.values().toList())

    @After
    fun tearDown() {
        upgradeRecords(context).edit().clear().commit()
        old.delete()
    }

    private fun record(done: List<Category>) {
        val editor = upgradeRecords(context).edit().clear()
        done.forEach { editor.putBoolean("done_${it.name}", true) }
        editor.commit()
    }

    @Test
    fun nothingIsRemovedWhileSomeKindIsStillOnItsWay() {
        record(Category.values().toList() - Category.WORDS)
        val journal = put("bootstrap/state/user/msime_user.db")

        assertFalse(removeReleasedData(context, old.files))

        assertTrue(journal.exists())
    }

    @Test
    fun aKindThatFailedKeepsTheOldDataUntilItIsGivenUp() {
        upgradeRecords(context).edit().remove("done_WORDS").putString("failed_WORDS", "IOException").commit()
        val journal = put("bootstrap/state/user/msime_user.db")

        assertFalse(removeReleasedData(context, old.files))
        assertTrue(journal.exists())

        val upgrade = LegacyFixture(old.files, upgradeRecords(context)).upgrade()
        upgrade.forsake(Category.WORDS)
        upgrade.retry()

        assertFalse(upgrade.pending())
        assertTrue(removeReleasedData(context, old.files))
    }

    @Test
    fun packsThatFailedToComeOverKeepTheOldDataUntilTheyAreGivenUp() {
        upgradeRecords(context).edit().remove("done_PACKS").commit()
        val pack = put("bootstrap/state/plugins/phrase_table/a/plugin.toml")
        File(old.files, "packs").writeText("x")
        val upgrade = LegacyFixture(old.files, upgradeRecords(context)).upgrade()

        upgrade.prepare()

        assertTrue(Category.PACKS in upgrade.failures())
        assertEquals(1, upgrade.held(Category.PACKS))
        assertFalse(removeReleasedData(context, old.files))
        assertTrue(pack.exists())

        upgrade.forsake(Category.PACKS)

        assertTrue(removeReleasedData(context, old.files))
    }

    @Test
    fun givingUpOnPacksDoesNotReachAKindThisAppDoesNotKnow() {
        upgradeRecords(context).edit().remove("done_PACKS").putString("failed_PACKS", "IOException").commit()
        val pack = put("bootstrap/state/plugins/keys/a/plugin.toml")

        LegacyFixture(old.files, upgradeRecords(context)).upgrade().forsake(Category.PACKS)

        assertFalse(removeReleasedData(context, old.files))
        assertTrue(pack.exists())
    }

    private fun put(path: String) = File(old.files, path).apply {
        parentFile?.mkdirs()
        writeText("x")
    }

    private fun refused(arrange: () -> Unit) {
        record(Category.values().toList())
        old.delete()
        val journal = put("bootstrap/state/user/msime_user.db")
        arrange()

        assertFalse(removeReleasedData(context, old.files))
        assertTrue(journal.exists())
    }

    private fun listed(item: String) = upgradeRecords(context).edit().putStringSet("unsupported", setOf(item)).commit()

    @Test
    fun contentStillToBeBroughtOverKeepsTheOldDataFromBeingRemoved() {
        refused { old.preferences("""{"custom_theme":{"candidate_skin":"x"}}""") }
        refused { old.android("""{"general.app_theme":"chunya"}""") }
        refused { listed("skins_skipped:1") }
        refused { listed("broken_file:CustomSkins/library.json") }
        refused { put("bootstrap/state/skins/a/skin.toml") }
        refused { put("bootstrap/state/plugins/keys/a/plugin.toml") }
        refused { listed("disabled_phrases:1") }
        refused { listed("broken_phrase_table:?") }
        refused { put("bootstrap/state/vocabulary-wordbooks/mine.json") }
        refused { old.write("vocabulary-progress.json", """{"cards":{"mine":{"word":{}}}}""") }
        refused { old.write("DictionaryCollections/index.json", """{"collections":[{"id":"1","enabled":false}]}""") }
    }

    @Test
    fun contentThatCannotBeReadCountsAsThere() {
        refused { put("bootstrap/state/preferences.json") }
        refused { put("bootstrap/state/android-settings.json") }
        refused {
            put("bootstrap/state/plugins/phrase_table/a/plugin.toml")
            upgradeRecords(context).edit().putString("failed_PHRASES", "IOException").commit()
        }
    }

    @Test
    fun whatHasAlreadyComeOverDoesNotKeepTheOldData() {
        old.preferences("""{"global_theme":"ink"}""")
        old.write("CustomSkins/library.json", """[{"id":"a","name":"a","design":{}}]""")
        put("bootstrap/state/plugins/phrase_table/a/plugin.toml")
        put("bootstrap/state/plugins/helpcode/b/plugin.toml")
        bringOver()

        assertTrue(removeReleasedData(context, old.files))
    }

    private fun bringOver() = PackStore.at(old.files)
        .adopt(File(old.files, "bootstrap/state/plugins"), LegacyChoice(emptyMap(), emptyList()))

    @Test
    fun replyTemplatesAreSetAsideOnlyOnceNoPackIsStillWaiting() {
        put("CommunityLibrary.json").writeText("""[{"id":"1","kind":"reply"}]""")
        put("bootstrap/state/plugins/phrase_table/a/plugin.toml")

        assertFalse(removeReleasedData(context, old.files))
        assertTrue(File(old.files, "CommunityLibrary.json").exists())
        assertFalse(File(old.files, "community_replies.json").exists())

        bringOver()

        assertTrue(removeReleasedData(context, old.files))
        assertTrue(File(old.files, "community_replies.json").exists())
        assertFalse(File(old.files, "bootstrap").exists())
    }

    @Test
    fun aPackThatHasNotComeOverKeepsTheOldData() {
        refused {
            put("bootstrap/state/plugins/phrase_table/a/plugin.toml")
            bringOver()
            put("bootstrap/state/plugins/sound/b/plugin.toml")
        }
    }

    @Test
    fun aPackDeletedInThisAppAfterComingOverDoesNotKeepTheOldData() {
        record(Category.values().toList())
        put("bootstrap/state/plugins/phrase_table/a/plugin.toml")
        bringOver()
        assertTrue(PackStore.at(old.files).remove(PackKind.PHRASE_TABLE, "a"))

        assertTrue(removeReleasedData(context, old.files))
    }

    private fun upgraded(vararg skins: String) {
        record(listOf(Category.RECENTS, Category.APP_MODES))
        old.delete()
        old.preferences("""{"global_theme":"custom","custom_theme":{"keyboard":{"accent":3}}}""")
        old.write("CustomSkins/library.json", skins.joinToString(",", "[", "]"))
    }

    private fun upgrade() {
        LegacyFixture(old.files, upgradeRecords(context)).run()
    }

    private fun skin(id: String) = """{"id":"$id","name":"$id","design":{}}"""

    private fun appLibrary() = File(old.files, "keyboard_skins")

    @Test
    fun removalComesBackOnceEverySkinHasComeOver() {
        appLibrary().deleteRecursively()
        upgraded(skin("a"), skin("b"))
        upgrade()

        assertFalse(keepsReleasedContent(context, old.files))
        assertTrue(removeReleasedData(context, old.files))
    }

    @Test
    fun aSkinThatDidNotComeOverKeepsTheOldData() {
        val cases = mapOf(
            "unreadable entry" to { upgraded(skin("a"), """{"id":"b"}""") },
            "over the limit" to { upgraded(*Array(201) { skin("s$it") }) },
            "unreadable library" to { upgraded("{") },
            "library not written" to {
                upgraded(skin("a"))
                appLibrary().apply { parentFile?.mkdirs() }.writeText("x")
            }
        )
        for ((case, arrange) in cases) {
            appLibrary().deleteRecursively()
            arrange()
            upgrade()

            assertFalse(case, removeReleasedData(context, old.files))
            assertTrue(case, File(old.files, "bootstrap/state/CustomSkins/library.json").exists())
        }
    }

    @Test
    fun onlyTheReleasedApplicationsFilesAndPreferencesAreRemoved() {
        val gone = listOf(
            "bootstrap/state/typing-statistics.json",
            "MSIME/clipboard_history.json",
            "runtime-options.json",
            "voice-models/a",
            "sound-packs/b",
            "clipboard-visitor/MSIME/c",
            "CommunityLibrary.json",
            "cloud-clipboard-keystore",
            "keyboard-skin-hint.json",
            "debug/a",
            "notices/a",
            "voice-handoff/a",
            "bootstrap.lock"
        ).map(::put)
        File(old.files, "CommunityLibrary.json").writeText("[]")
        val kept = listOf(
            "userdata/journal",
            "dict/pinyin.dict",
            "models/m",
            "helpcode/custom/a.txt",
            "custom_translations.txt",
            "user_dict.tsv.migrated"
        ).map(::put)
        context.getSharedPreferences(
            "msime_account_session_v2",
            Context.MODE_PRIVATE
        ).edit().putString("t", "x").commit()
        context.getSharedPreferences("msime_settings", Context.MODE_PRIVATE).edit().putString("t", "kept").commit()

        removeReleasedData(context, old.files)

        assertEquals(emptyList<File>(), gone.filter { it.exists() })
        assertEquals(kept, kept.filter { it.exists() })
        assertTrue(context.getSharedPreferences("msime_account_session_v2", Context.MODE_PRIVATE).all.isEmpty())
        assertEquals("kept", context.getSharedPreferences("msime_settings", Context.MODE_PRIVATE).getString("t", ""))
    }

    @Test
    fun theSavedReplyTemplatesMoveToTheApplicationsOwnFile() {
        val templates = """[{"id":"1","kind":"reply","content":{"prompt":"礼貌地回"}}]"""
        put("CommunityLibrary.json").writeText(templates)

        assertTrue(removeReleasedData(context, old.files))

        assertFalse(File(old.files, "CommunityLibrary.json").exists())
        assertEquals(templates, File(old.files, "community_replies.json").readText())
    }

    @Test
    fun templatesThatCannotBeMovedStayWhereTheyAre() {
        put("CommunityLibrary.json")
        put("community_replies.json/in-the-way")

        removeReleasedData(context, old.files)

        assertTrue(File(old.files, "CommunityLibrary.json").exists())
    }

    @Test
    fun afterCleaningThereIsNoOldDataAnyMore() {
        old.preferences("""{}""")
        assertTrue(old.upgrade().hasReleasedData())

        removeReleasedData(context, old.files)

        assertEquals(false, old.upgrade().hasReleasedData())
    }

    @Test
    fun anItemThisAppDoesNotKnowKeepsTheOldData() {
        refused { listed("never_written:1") }
        refused { upgradeRecords(context).edit().putStringSet("notices", setOf("never_written")).commit() }
    }
}
