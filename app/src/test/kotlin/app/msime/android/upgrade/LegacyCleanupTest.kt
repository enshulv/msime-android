package app.msime.android.upgrade

import android.content.Context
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

    private fun put(path: String) = File(old.files, path).apply {
        parentFile?.mkdirs()
        writeText("x")
    }

    @Test
    fun onlyTheReleasedApplicationsFilesAndPreferencesAreRemoved() {
        val gone = listOf(
            "bootstrap/state/preferences.json",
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
    fun afterCleaningThereIsNoOldDataAnyMore() {
        put("bootstrap/state/preferences.json")
        assertTrue(old.upgrade().hasReleasedData())

        removeReleasedData(context, old.files)

        assertEquals(false, old.upgrade().hasReleasedData())
    }
}
