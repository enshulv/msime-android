/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.dictionary

import android.content.Intent
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import androidx.appcompat.app.AlertDialog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN")
class AddPhraseTest {
    private fun opened(): Pair<DictionaryActivity, AlertDialog> {
        val intent = Intent(RuntimeEnvironment.getApplication(), DictionaryActivity::class.java)
            .putExtra(DictionaryActivity.EXTRA_ADD_PHRASE, true)
        val activity = Robolectric.buildActivity(DictionaryActivity::class.java, intent).setup().visible().get()
        shadowOf(Looper.getMainLooper()).idle()
        return activity to (ShadowDialog.getLatestDialog() as AlertDialog)
    }

    private fun fields(view: View): List<EditText> = when (view) {
        is EditText -> listOf(view)
        is ViewGroup -> (0 until view.childCount).flatMap { fields(view.getChildAt(it)) }
        else -> emptyList()
    }

    @Test
    fun itAsksForThePhraseUnderTheCodeOfTheCommonOnes() {
        val (_, dialog) = opened()

        assertEquals(listOf("", "cyy", ""), fields(dialog.window!!.decorView).map { it.text.toString() })
    }

    @Test
    fun savingOrGivingUpGoesBackToWhereItCameFrom() {
        val (saving, dialog) = opened()
        fields(dialog.window!!.decorView).first().setText("新加的话")
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(saving.isFinishing)

        val (leaving, second) = opened()
        second.getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(leaving.isFinishing)
    }
}
