/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.dictionary

import android.content.ClipboardManager
import android.content.Intent
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ListView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import app.msime.android.R
import app.msime.android.core.MsimeEngine
import app.msime.android.data.BundledDictionaries
import app.msime.android.data.DictionaryRepository
import app.msime.android.data.EntryPage
import app.msime.android.data.WordKind
import app.msime.android.home.exportFileName
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.tabs.TabLayout
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowToast

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN")
class DictionaryActivityTest {
    private fun views(view: View): List<View> = listOf(view) + when (view) {
        is ViewGroup -> (0 until view.childCount).flatMap { views(view.getChildAt(it)) }
        else -> emptyList()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun textsAfterOpeningWith(content: String): List<String> {
        val directory = RuntimeEnvironment.getApplication().filesDir.apply { mkdirs() }
        File(directory, "user_dict.tsv").writeText(content)
        val activity = Robolectric.buildActivity(DictionaryActivity::class.java).setup().get()
        idle()
        return views(activity.findViewById(android.R.id.content)).filterIsInstance<TextView>()
            .map { it.text.toString() }
    }

    @Test
    fun linesOfTheOldFileThatCouldNotBeReadAreCountedOnThePage() {
        val notice = RuntimeEnvironment.getApplication().getString(R.string.dictionary_unimported_lines, 2)
        val shown = textsAfterOpeningWith("only-one-column\nk\t\t1\nni'hao\t你好\t1\n")

        assertTrue(shown.toString(), notice in shown)
    }

    @Test
    fun aCleanOldFileShowsNoNotice() {
        val shown = textsAfterOpeningWith("=msime\tMsime\t1\ndz\t我的地址\t1\n")
        val opening = RuntimeEnvironment.getApplication().getString(R.string.dictionary_unimported_lines, 0)
            .substringBefore("0")

        assertTrue(shown.toString(), shown.none { it.startsWith(opening) })
    }

    @Test
    fun aListWithNothingInItLeavesNoBlankCard() {
        val activity = Robolectric.buildActivity(DictionaryActivity::class.java).setup().visible().get()
        idle()
        val list = views(activity.findViewById(android.R.id.content)).filterIsInstance<ListView>().first()

        assertEquals(0, list.adapter.count)
        assertEquals(View.GONE, list.visibility)
    }

    private fun <T> phrases(action: (DictionaryRepository) -> T): T = MsimeEngine().use {
        BundledDictionaries.open(it, RuntimeEnvironment.getApplication())
        action(DictionaryRepository(it))
    }

    private fun weightAfterEditing(change: (text: EditText, weight: EditText) -> Unit): Long {
        phrases { it.import(WordKind.PHRASE, "dz\t旧地址\t-3", false) }
        val activity = Robolectric.buildActivity(DictionaryActivity::class.java).setup().visible().get()
        idle()
        val content = activity.findViewById<View>(android.R.id.content)
        val tabs = views(content).filterIsInstance<TabLayout>().single()
        val wanted = activity.getString(R.string.dictionary_tab_phrases)
        tabs.selectTab((0 until tabs.tabCount).map { tabs.getTabAt(it)!! }.single { it.text == wanted })
        idle()
        val list = views(content).filterIsInstance<ListView>().single { it.isShown && it.adapter.count == 1 }
        list.performItemClick(list.adapter.getView(0, null, list), 0, 0)
        idle()
        val dialog = ShadowDialog.getLatestDialog() as AlertDialog
        val fields = views(dialog.window!!.decorView).filterIsInstance<EditText>()
        change(fields.first(), fields.last())
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        idle()
        return phrases {
            (it.entries(WordKind.PHRASE).page("", 0, 10) as EntryPage.Found).entries.single().weight
        }
    }

    @Test
    fun correctingTheTextOfAPhraseKeepsItsNegativeWeight() {
        assertEquals(-3L, weightAfterEditing { text, _ -> text.setText("新地址") })
    }

    @Test
    fun aNegativeWeightCanBeTypedForAPhrase() {
        val typed = weightAfterEditing { _, weight ->
            weight.text.clear()
            weight.append("-30")
        }

        assertEquals(-30L, typed)
    }

    @Test
    fun aWeightTooLargeToReadIsRefusedInsteadOfBecomingTheDefault() {
        val kept = weightAfterEditing { _, weight -> weight.setText("99999999999999999999") }

        assertEquals(-3L, kept)
        val refusal = RuntimeEnvironment.getApplication().getString(R.string.dictionary_error_weight_large)
        assertEquals(refusal, ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun aLearnedEnglishWordIsListedWithoutItsInternalKey() {
        val directory = RuntimeEnvironment.getApplication().filesDir.apply { mkdirs() }
        File(directory, "user_dict.tsv").writeText("=msime\tMsime\t3\n")

        val activity = Robolectric.buildActivity(DictionaryActivity::class.java).setup().get()
        idle()
        val content = activity.findViewById<View>(android.R.id.content)
        val tabs = views(content).filterIsInstance<TabLayout>().single()
        val english = activity.getString(R.string.dictionary_tab_english)
        tabs.selectTab((0 until tabs.tabCount).map { tabs.getTabAt(it)!! }.single { it.text == english })
        idle()

        val shown = views(content).filterIsInstance<TextView>().map { it.text.toString() }.filter { "Msime" in it }
        assertTrue(shown.toString(), shown.isNotEmpty())
        assertTrue(shown.toString(), shown.none { "=msime" in it })
    }

    private fun phrasePage(): DictionaryActivity {
        phrases { it.import(WordKind.PHRASE, "dz\t旧地址\t1\nyx\t旧邮箱\t1", false) }
        val activity = Robolectric.buildActivity(DictionaryActivity::class.java).setup().visible().get()
        idle()
        val tabs = views(activity.findViewById(android.R.id.content)).filterIsInstance<TabLayout>().single()
        val wanted = activity.getString(R.string.dictionary_tab_phrases)
        tabs.selectTab((0 until tabs.tabCount).map { tabs.getTabAt(it)!! }.single { it.text == wanted })
        idle()
        return activity
    }

    private fun DictionaryActivity.choose(item: Int) {
        val toolbar = findViewById<MaterialToolbar>(R.id.toolbar)
        assertTrue(toolbar.menu.performIdentifierAction(item, 0))
        idle()
    }

    private fun DictionaryActivity.askToDeleteAll(): AlertDialog {
        val list = views(findViewById(android.R.id.content)).filterIsInstance<ListView>()
            .single { it.isShown && it.adapter.count == 2 }
        list.onItemLongClickListener!!.onItemLongClick(list, list, 0, 0)
        idle()
        choose(R.string.dictionary_select_all)
        choose(R.string.dictionary_delete)
        return ShadowDialog.getLatestDialog() as AlertDialog
    }

    private fun AlertDialog.message() = findViewById<TextView>(android.R.id.message)!!.text.toString()

    private fun AlertDialog.answer(button: Int) {
        getButton(button).performClick()
        idle()
    }

    private fun storedPhrases() = phrases {
        (it.entries(WordKind.PHRASE).page("", 0, 10) as EntryPage.Found).entries.map { entry -> entry.text }.toSet()
    }

    @Test
    fun deletingSeveralPhrasesAsksOnceAndReportsHowManyWentAway() {
        val activity = phrasePage()
        val question = activity.askToDeleteAll()

        assertEquals(activity.getString(R.string.dictionary_delete_many, 2), question.message())
        question.answer(AlertDialog.BUTTON_POSITIVE)

        assertEquals(1, ShadowDialog.getShownDialogs().size)
        assertEquals(activity.getString(R.string.dictionary_removed, 2), ShadowToast.getTextOfLatestToast())
        assertEquals(emptySet<String>(), storedPhrases())
    }

    @Test
    fun cancellingTheQuestionKeepsEveryPhrase() {
        phrasePage().askToDeleteAll().answer(AlertDialog.BUTTON_NEGATIVE)

        assertEquals(setOf("旧地址", "旧邮箱"), storedPhrases())
    }

    @Test
    fun phrasesThatCouldNotBeDeletedAreCountedWithTheFirstReason() {
        val activity = phrasePage()
        val question = activity.askToDeleteAll()
        val source = DictionaryRepository(activity.engine).entries(WordKind.PHRASE)
        val gone = (source.page("", 0, 10) as EntryPage.Found).entries.first()
        assertNull(source.remove(gone))

        question.answer(AlertDialog.BUTTON_POSITIVE)

        val reason = activity.getString(R.string.dictionary_error_missing)
        assertEquals(
            activity.getString(R.string.dictionary_partly_removed, 1, 1, reason),
            ShadowToast.getTextOfLatestToast()
        )
    }

    @Test
    fun thePhraseMenuExportsEveryPhraseToTheClipboard() {
        val activity = phrasePage()

        activity.choose(R.string.dictionary_export_clipboard)

        val clipboard = activity.getSystemService(ClipboardManager::class.java)
        val copied = clipboard.primaryClip!!.getItemAt(0).text.toString()
        assertTrue(copied, "dz\t旧地址" in copied && "yx\t旧邮箱" in copied)
    }

    @Test
    fun thePhraseMenuAsksWhereToSaveTheExportedFile() {
        val activity = phrasePage()

        activity.choose(R.string.dictionary_export_file)

        val asked = shadowOf(activity).nextStartedActivityForResult.intent
        assertEquals(Intent.ACTION_CREATE_DOCUMENT, asked.action)
        assertEquals(exportFileName(activity.resources, WordKind.PHRASE), asked.getStringExtra(Intent.EXTRA_TITLE))
    }
}
