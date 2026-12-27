/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.dictionary

import android.app.Activity
import android.content.DialogInterface
import android.content.Intent
import android.net.Uri
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.SwitchCompat
import app.msime.android.R
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.tabs.TabLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

private const val WAIT_STEPS = 1000
private const val WAIT_STEP_MILLIS = 10L
private const val SOURCE = "demo"
private const val TOWER = "水杉塔"
private const val GROVE = "水杉林"

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-420dpi")
class SeedDeletionTest {
    private lateinit var screen: DictionaryActivity

    @Before
    fun aPageWithOneImportedDictionary() {
        Class.forName("app.msime.android.resources.AppResourcesKt")
            .getDeclaredField("shared")
            .also { it.isAccessible = true }
            .set(null, null)
        screen = Robolectric.buildActivity(DictionaryActivity::class.java).setup().visible().get()
        val tabs = views().filterIsInstance<TabLayout>().single()
        checkNotNull(tabs.getTabAt(tabs.tabCount - 1)).select()
        idle()
        val uri = Uri.parse("content://seeds/$SOURCE.txt")
        shadowOf(screen.contentResolver).registerInputStream(uri, "$TOWER\n$GROVE\n".byteInputStream())
        views().filterIsInstance<MaterialButton>()
            .first { it.text.toString() == screen.getString(R.string.seed_import) }
            .performClick()
        val request = shadowOf(screen).nextStartedActivityForResult
        shadowOf(screen).receiveResult(request.intent, Activity.RESULT_OK, Intent().setData(uri))
        await { "成功导入 2 条" in message(latestDialog()) }
        latestDialog()?.dismiss()
        idle()
    }

    @Test
    fun cancellingTheQuestionKeepsTheDictionary() {
        openSource()

        val question = chooseDelete()
        assertEquals(screen.getString(R.string.seed_delete_question, SOURCE), message(question))
        press(question, DialogInterface.BUTTON_NEGATIVE)

        assertTrue(texts().toString(), "$SOURCE  ${count(2)}" in texts())
        assertEquals(setOf(TOWER, GROVE), rows())
    }

    @Test
    fun aDeletedDictionaryLeavesThePageAtOnce() {
        openSource()

        press(chooseDelete(), DialogInterface.BUTTON_POSITIVE)

        assertTrue(texts().toString(), screen.getString(R.string.seed_none) in texts())
        assertTrue(views().filterIsInstance<SwitchCompat>().isEmpty())
        assertEquals(emptySet<String>(), rows())
    }

    @Test
    fun aSwitchedOffDictionaryCanStillBeDeleted() {
        views().filterIsInstance<SwitchCompat>().single().isChecked = false
        idle()
        openSource()

        press(chooseDelete(), DialogInterface.BUTTON_POSITIVE)

        assertTrue(texts().toString(), screen.getString(R.string.seed_none) in texts())
    }

    @Test
    fun aLongPressedWordGoesOnlyAfterTheQuestionIsAnswered() {
        openSource()

        row(TOWER).performLongClick()
        idle()
        val refused = checkNotNull(latestDialog())
        assertEquals(screen.getString(R.string.dictionary_delete_one, TOWER), message(refused))
        press(refused, DialogInterface.BUTTON_NEGATIVE)
        assertEquals(setOf(TOWER, GROVE), rows())

        row(TOWER).performLongClick()
        idle()
        press(checkNotNull(latestDialog()), DialogInterface.BUTTON_POSITIVE)

        assertEquals(setOf(GROVE), rows())
        assertTrue(texts().toString(), "$SOURCE  ${count(1)}" in texts())
    }

    @Test
    fun theDeleteButtonOfTheEditorAsksASecondTime() {
        openSource()

        row(TOWER).performClick()
        idle()
        val editor = checkNotNull(latestDialog())
        press(editor, DialogInterface.BUTTON_NEUTRAL)
        val question = checkNotNull(latestDialog())
        assertNotSame(editor, question)
        assertEquals(screen.getString(R.string.dictionary_delete_one, TOWER), message(question))
        assertEquals(setOf(TOWER, GROVE), rows())

        press(question, DialogInterface.BUTTON_POSITIVE)

        assertEquals(setOf(GROVE), rows())
        assertTrue(texts().toString(), "$SOURCE  ${count(1)}" in texts())
    }

    private fun count(words: Int): String = screen.getString(R.string.seed_count, words)

    private fun openSource() {
        views().filterIsInstance<TextView>().single { it.text.startsWith("$SOURCE\n") }.performClick()
        await { rows() == setOf(TOWER, GROVE) }
    }

    private fun chooseDelete(): AlertDialog {
        val menu = views().filterIsInstance<MaterialToolbar>().single().menu
        assertTrue(menu.performIdentifierAction(R.string.seed_delete, 0))
        idle()
        return checkNotNull(latestDialog())
    }

    private fun press(dialog: AlertDialog, button: Int) {
        dialog.getButton(button).performClick()
        idle()
    }

    private fun latestDialog() = ShadowDialog.getLatestDialog() as? AlertDialog

    private fun message(dialog: AlertDialog?) =
        dialog?.findViewById<TextView>(android.R.id.message)?.text?.toString().orEmpty()

    private fun rowViews(): List<TextView> = views().filterIsInstance<TextView>().filter { "   [" in it.text }

    private fun rows(): Set<String> = rowViews().map { it.text.toString().substringBefore("   [") }.toSet()

    private fun row(word: String): TextView = rowViews().single { it.text.startsWith("$word   [") }

    private fun texts(): List<String> = views().filterIsInstance<TextView>().map { it.text.toString() }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun await(reached: () -> Boolean) {
        for (step in 0 until WAIT_STEPS) {
            idle()
            if (reached()) return
            Thread.sleep(WAIT_STEP_MILLIS)
        }
        throw AssertionError("still waiting: " + texts())
    }

    private fun views(): List<View> {
        fun below(view: View): List<View> = listOf(view) +
            if (view is ViewGroup) (0 until view.childCount).flatMap { below(view.getChildAt(it)) } else emptyList()
        return below(screen.findViewById(android.R.id.content))
    }
}
