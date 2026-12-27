package app.msime.android.ime

import android.content.Context
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import app.msime.android.R
import app.msime.android.settings.ReleasedGaps
import app.msime.android.settings.upgradeRecords
import app.msime.android.upgrade.Category
import app.msime.android.upgrade.NoteKind
import app.msime.android.upgrade.NoteWording
import app.msime.android.upgrade.UpgradeRunner
import java.io.File
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
class ReleasedDataStateTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    @Before
    fun setUp() {
        upgradeRecords(context).edit().clear().commit()
        File(context.filesDir, "bootstrap/state").mkdirs()
    }

    @After
    fun tearDown() {
        val until = System.nanoTime() + 60_000_000_000L
        while (UpgradeRunner.running && System.nanoTime() < until) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
        upgradeRecords(context).edit().clear().commit()
        File(context.filesDir, "bootstrap").deleteRecursively()
    }

    private fun settle(failed: Set<Category> = emptySet(), unsupported: Set<String> = emptySet()) {
        val editor = upgradeRecords(context).edit()
        for (category in Category.values()) {
            if (category in failed) {
                editor.putString("failed_${category.name}", "IOException").putInt("fails_${category.name}", 2)
            } else {
                editor.putBoolean("done_${category.name}", true)
            }
        }
        editor.putStringSet("unsupported", unsupported).commit()
    }

    private fun open() = Robolectric.buildActivity(ReleasedDataActivity::class.java).setup().get()

    private fun texts(view: View): List<String> = when (view) {
        is TextView -> listOf(view.text.toString())
        is ViewGroup -> (0 until view.childCount).flatMap { texts(view.getChildAt(it)) }
        else -> emptyList()
    }

    private fun ReleasedDataActivity.shown() = texts(window.decorView)

    private fun find(view: View, text: String): View? = when {
        view is TextView && view.text.toString() == text -> view
        view is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { find(view.getChildAt(it), text) }
        else -> null
    }

    @Test
    fun whileTheDataIsStillComingNothingIsCalledDoneAndNothingCanBeRemoved() {
        val shown = open().shown()

        assertTrue(context.getString(R.string.released_data_working) in shown)
        assertFalse(context.getString(R.string.released_data_all) in shown)
        assertFalse(context.getString(R.string.released_data_remove) in shown)
    }

    @Test
    fun everythingBroughtOverIsSaidOnlyWhenNothingStaysBehind() {
        settle()

        val shown = open().shown()

        assertTrue(context.getString(R.string.released_data_all) in shown)
        assertTrue(context.getString(R.string.released_data_remove) in shown)
    }

    @Test
    fun somethingLeftBehindIsNeverCalledBroughtOver() {
        settle(unsupported = setOf("cantonese:3"))

        val shown = open().shown()

        assertFalse(context.getString(R.string.released_data_all) in shown)
        assertTrue(context.getString(R.string.released_data_cantonese, "3") in shown)
    }

    @Test
    fun aKindThatCouldNotBeCountedSaysSoAndNamesAreReadable() {
        settle(unsupported = setOf("progress:?", "statistics:longestRun,achievements", "other_files:2"))

        val shown = open().shown()

        val unknown = context.getString(R.string.released_data_uncounted)
        assertTrue(context.getString(R.string.released_data_progress, unknown) in shown)
        val names = listOf(R.string.released_data_stat_longest_run, R.string.released_data_stat_achievements)
            .joinToString("、") { context.getString(it) }
        assertTrue(context.getString(R.string.released_data_statistics_reset, names) in shown)
        assertTrue(context.getString(R.string.released_data_other_files, "2") in shown)
    }

    @Test
    fun aNoticeIsShownWithoutCountingAsALoss() {
        settle()
        upgradeRecords(context).edit().putStringSet("notices", setOf("webdav_remote")).commit()

        val shown = open().shown()

        assertTrue(context.getString(R.string.released_data_all) in shown)
        assertTrue(context.getString(R.string.released_data_webdav_remote) in shown)
    }

    @Test
    fun heldBackClipboardHistoryCanBeAskedFor() {
        settle(unsupported = setOf("clipboard_withheld:2"))

        val shown = open().shown()

        assertTrue(context.getString(R.string.released_data_clipboard_withheld, "2") in shown)
        assertTrue(context.getString(R.string.released_data_bring_clipboard) in shown)
    }

    @Test
    fun theRemovalQuestionNamesEveryThingThatWouldBeLost() {
        settle(failed = setOf(Category.WORDS), unsupported = setOf("cantonese:3"))
        val screen = open()
        screen.forsake(R.string.released_data_words)

        find(screen.window.decorView, context.getString(R.string.released_data_remove))!!.performClick()

        val asked = texts(ShadowDialog.getLatestDialog().window!!.decorView).joinToString("\n")
        assertTrue(context.getString(R.string.released_data_remove_failed) in asked)
        assertTrue(context.getString(R.string.released_data_words) in asked)
        assertTrue(context.getString(R.string.released_data_cantonese, "3") in asked)
    }

    private fun ReleasedDataActivity.forsake(category: Int) {
        val label = context.getString(R.string.released_data_forsake, context.getString(category))
        find(window.decorView, label)!!.performClick()
        (ShadowDialog.getLatestDialog() as AlertDialog).getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun aFailedKindHidesTheRemovalUntilEachOneIsGivenUp() {
        settle(failed = setOf(Category.WORDS, Category.PHRASES))
        val screen = open()
        val remove = context.getString(R.string.released_data_remove)
        assertFalse(remove in screen.shown())

        screen.forsake(R.string.released_data_words)
        assertFalse(remove in screen.shown())

        screen.forsake(R.string.released_data_phrases)
        assertTrue(remove in screen.shown())
    }

    @Test
    fun aFailedKindCanBeTriedAgain() {
        settle(failed = setOf(Category.WORDS))

        assertTrue(context.getString(R.string.released_data_retry) in open().shown())
    }

    @Test
    fun anItemThisAppDoesNotKnowIsNotCalledAKey() {
        settle(unsupported = setOf("never_written:1", "never_written_either", "disabled_phrases:3"))

        val shown = texts(open().window.decorView)

        assertTrue(shown.none { "密钥" in it })
        assertTrue(shown.count { it == "有一项旧数据没有带过来，旧数据还留着" } == 1)
    }

    @Test
    fun aRetiredRecordThatKeepsNothingIsNotMentioned() {
        settle(unsupported = setOf("theme", "phrase_positions:2"))

        val shown = texts(open().window.decorView)

        assertTrue(context.getString(R.string.released_data_all) in shown)
        assertTrue(shown.none { "密钥" in it })
        assertTrue(releasedGapsOf(context) == ReleasedGaps.Known(emptyList()))
    }

    @Test
    fun aRecordNeverShownByItselfStillSaysWhyRemovalIsHeldBack() {
        settle(unsupported = setOf("disabled_phrases:3"))

        val shown = open().shown()

        assertTrue("有一项旧数据没有带过来，旧数据还留着" in shown)
        assertFalse(context.getString(R.string.released_data_remove) in shown)
    }

    @Test
    fun onceTheOldDataIsGoneNothingSaysItIsStillThere() {
        File(context.filesDir, "bootstrap").deleteRecursively()
        val kinds = NoteKind.values()
            .filter { it.wording is NoteWording.Message || it == NoteKind.DISABLED_PHRASES }
        settle(unsupported = kinds.map { if (':' in it.stored) it.stored else "${it.stored}:2" }.toSet())

        val shown = texts(open().window.decorView)

        assertTrue(context.getString(R.string.released_data_none) in shown)
        val claims = listOf("还留着", "原文件没动", "旧文件没动", "旧文件里", "原样保留", "自动补上")
        assertTrue(
            shown.filter { line -> claims.any(line::contains) }.toString(),
            shown.none { line ->
                claims.any(line::contains)
            }
        )
        for (start in listOf("旧版皮肤库读不出来", "有 2 个短语表读不出来", "有 2 个辅助码表读不出来", "旧版的设置文件读不出")) {
            assertTrue(start, shown.any { it.startsWith(start) })
        }
        assertTrue(shown.any { "旧版插件包" in it })
        assertTrue("有一项旧数据没有带过来" in shown)
    }

    @Test
    fun theTwoPluginLinesSayWhichPluginsEachOneCounts() {
        settle(unsupported = setOf("plugins:1", "packs_kept_out:2"))

        val shown = texts(open().window.decorView)

        assertTrue("$shown", shown.any { it.startsWith("有 1 个本应用不认得种类的旧版插件") })
        assertTrue("$shown", shown.any { it.startsWith("有 2 个本应用支持种类的旧版插件包") })
    }
}
