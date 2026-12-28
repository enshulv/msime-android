/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.content.Intent
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import app.msime.android.engine.Departure
import app.msime.android.engine.leave
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsActivity
import app.msime.android.settings.SettingsStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN")
class LearningSettingsTest {
    private val screen by lazy {
        val intent = Intent(application, SettingsActivity::class.java)
            .putExtra(SettingsActivity.EXTRA_PAGE, "CANDIDATES")
            .putExtra(SettingsActivity.EXTRA_ANCHOR, SettingKeys.FrequencyAdjustmentLinearStep.KEY)
        Robolectric.buildActivity(SettingsActivity::class.java, intent).setup().get()
    }

    private fun descendants(view: View): Sequence<View> = sequence {
        yield(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) yieldAll(descendants(view.getChildAt(i)))
    }

    private fun texts() = descendants(screen.window.decorView).filterIsInstance<TextView>()
        .map { it.text.toString() }.toList()

    private fun dialogFor(title: String): AlertDialog {
        val label = descendants(screen.window.decorView).filterIsInstance<TextView>()
            .first { it.text.toString() == title }
        generateSequence<View>(label) { it.parent as? View }.first { it.hasOnClickListeners() }.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        return ShadowDialog.getLatestDialog() as AlertDialog
    }

    private fun labels(dialog: AlertDialog) =
        (0 until dialog.listView.adapter.count).map { dialog.listView.adapter.getItem(it).toString() }

    private fun choose(title: String, label: String) {
        val dialog = dialogFor(title)
        shadowOf(dialog.listView).performItemClick(labels(dialog).indexOf(label))
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun ServiceHarness.placeOf(word: String): Int {
        engine.leave(Departure.CANCELLED)
        type("gongshi")
        return engine.candidates().indexOfFirst { it.text == word }
    }

    private fun ServiceHarness.pick(word: String) {
        val place = placeOf(word)
        assertTrue("$word is not offered", place > 0)
        keys.onCandidateSelected(place)
    }

    @Test
    fun theLearningSectionOffersTheFiveFrequencySettings() {
        val settings = SettingsStore(application)
        settings.setInt(SettingKeys.InputSchema.STORAGE, WUBI)
        settings.setInt(SettingKeys.FrequencyAdjustmentMode.STORAGE, LINEAR)
        val shown = texts()
        for (title in listOf("常用词怎么前移", "五笔调频方式", "日文调频方式", "选几次才前移", "线性步长")) {
            assertTrue("$title in $shown", title in shown)
        }
        assertEquals(listOf("关闭", "一次置顶", "折半", "线性", "一次置前"), labels(dialogFor("五笔调频方式")))
        assertEquals(listOf("1 次", "2 次", "3 次", "4 次", "5 次", "6 次"), labels(dialogFor("选几次才前移")))
        assertEquals(listOf("1 位", "2 位", "3 位", "4 位", "5 位", "6 位"), labels(dialogFor("线性步长")))
    }

    @Test
    fun choosingPinOnThePageMovesThePickedWordToTheFront() {
        choose("常用词怎么前移", "一次置顶")
        val keyboard = ServiceHarness()
        keyboard.pick("工时")
        assertEquals(0, keyboard.placeOf("工时"))
    }

    @Test
    fun turningAdjustmentOffKeepsTheOrder() {
        choose("常用词怎么前移", "关闭")
        val keyboard = ServiceHarness()
        val before = keyboard.placeOf("工时")
        keyboard.pick("工时")
        assertEquals(before, keyboard.placeOf("工时"))
    }

    @Test
    fun aTriggerCountOfTwoWaitsForTheSecondPick() {
        choose("常用词怎么前移", "一次置顶")
        choose("选几次才前移", "2 次")
        val keyboard = ServiceHarness()
        val before = keyboard.placeOf("工时")
        keyboard.pick("工时")
        assertEquals(before, keyboard.placeOf("工时"))
        keyboard.pick("工时")
        assertEquals(0, keyboard.placeOf("工时"))
    }

    private companion object {
        const val WUBI = 2
        const val LINEAR = 3
    }
}
