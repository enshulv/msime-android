/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.os.Looper
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.TextView
import app.msime.android.R
import app.msime.android.data.TableProblem
import app.msime.android.data.WubiTables
import app.msime.android.editor.Editors
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.ui.Prerequisites
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN")
class WubiTableServiceTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val tables get() = WubiTables(context.filesDir)

    private fun chooseWubi(version: Int, mixed: Boolean) {
        settingsPreferences().edit()
            .putInt("chinese_scheme", 2)
            .putInt("wubi_version", version)
            .putBoolean(SettingKeys.InputWubiMixedPinyin.STORAGE, mixed)
            .commit()
    }

    private fun ServiceHarness.startAgain() {
        val info = EditorInfo().also { it.inputType = android.text.InputType.TYPE_CLASS_TEXT }
        service.onStartInput(info, false)
        service.onStartInputView(info, false)
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun ServiceHarness.candidates(): List<String> = engine.candidates().map { it.text }

    private fun ServiceHarness.hint(): View = rootView.findViewById(R.id.wubi_table_hint)

    private fun import(version: Int, text: String) {
        val done = tables.import(version, text.byteInputStream(), context.cacheDir)
        assertEquals(TableProblem.NONE, done.problem)
    }

    @Test
    fun aVersionWithoutATableStillTypesPinyinAndSaysSoWithoutChangingSettings() {
        chooseWubi(2, mixed = false)
        val keyboard = ServiceHarness(editor = Editors.direct(""))
        assertTrue(File(context.filesDir, "dict/wubixsj.msd").delete())
        keyboard.startAgain()
        keyboard.type("nihao")
        assertTrue(keyboard.candidates().toString(), "你好" in keyboard.candidates())
        assertEquals(View.VISIBLE, keyboard.hint().visibility)
        assertEquals(false, settingsPreferences().getBoolean(SettingKeys.InputWubiMixedPinyin.STORAGE, true))
        assertEquals(2, settingsPreferences().getInt("wubi_version", -1))
    }

    @Test
    fun anImportedTableTypesAtOnceAndDeletingItBringsTheShippedOneBack() {
        chooseWubi(0, mixed = false)
        val editor = Editors.direct("")
        val keyboard = ServiceHarness(editor = editor)
        keyboard.type("gg")
        val shipped = keyboard.candidates().first()
        keyboard.press(app.msime.android.keyboard.KeyAction.Delete)
        keyboard.press(app.msime.android.keyboard.KeyAction.Delete)
        import(0, "测试词\tgg\n")
        keyboard.startAgain()
        keyboard.type("gg")
        assertEquals(listOf("测试词"), keyboard.candidates().take(1))
        keyboard.press(app.msime.android.keyboard.KeyAction.Delete)
        keyboard.press(app.msime.android.keyboard.KeyAction.Delete)
        assertTrue(tables.delete(0))
        keyboard.startAgain()
        keyboard.type("gg")
        assertEquals(shipped, keyboard.candidates().first())
        assertEquals(View.GONE, keyboard.hint().visibility)
    }

    @Test
    fun importingAfterwardsEndsTheHint() {
        chooseWubi(2, mixed = true)
        val keyboard = ServiceHarness(editor = Editors.direct(""))
        assertTrue(File(context.filesDir, "dict/wubixsj.msd").delete())
        keyboard.startAgain()
        assertEquals(View.VISIBLE, keyboard.hint().visibility)
        import(2, "测试词\tgg\n")
        keyboard.startAgain()
        assertEquals(View.GONE, keyboard.hint().visibility)
        keyboard.type("gg")
        assertEquals(listOf("测试词"), keyboard.candidates().take(1))
    }

    @Test
    fun theSettingsPageSaysWhichVersionHasNoTable() {
        chooseWubi(2, mixed = true)
        File(context.filesDir, "dict").mkdirs()
        val note = context.getString(R.string.need_wubi_table)
        assertTrue(note in Prerequisites(context).of(SettingKeys.InputWubiSchema.KEY)!!.message)
        import(2, "测试词\tgg\n")
        assertFalse(note in Prerequisites(context).of(SettingKeys.InputWubiSchema.KEY)!!.message)
    }

    @Test
    fun aRefusedImportKeepsTheTableThereWasAndNoPiecesOfTheNewOne() {
        import(1, "测试词\tgg\n")
        val before = tables.imported(1).readBytes()
        val refused = tables.import(1, "只是一句话\n".byteInputStream(), context.cacheDir)
        assertEquals(TableProblem.NOT_A_CODE_TABLE, refused.problem)
        val large = tables.import(1, "工\ta\n戈\ta\n".byteInputStream(), context.cacheDir, limit = 4)
        assertEquals(TableProblem.TOO_LARGE, large.problem)
        assertTrue(before.contentEquals(tables.imported(1).readBytes()))
        File(tables.imported(1).path + ".tmp").writeText("half")
        tables.discardPartial()
        assertEquals(listOf("wubi98.msd"), tables.imported(1).parentFile!!.list()!!.toList())
        assertFalse(context.cacheDir.list().orEmpty().any { "wubi" in it })
    }
}
