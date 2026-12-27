/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.SwitchCompat
import app.msime.android.R
import app.msime.android.dictionary.DictionaryActivity
import com.google.android.material.button.MaterialButton
import com.google.android.material.tabs.TabLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
private const val WORD = "水杉塔"
private const val TYPED = "shuishanta"

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN")
class SeedDictionaryWiringTest {
    @Before
    fun resourcesRootedInThisTest() {
        Class.forName("app.msime.android.resources.AppResourcesKt")
            .getDeclaredField("shared")
            .also { it.isAccessible = true }
            .set(null, null)
    }

    @Test
    fun anImportedFileShowsOnTheCandidateBarUntilItIsSwitchedOff() {
        val screen = dictionaryPage()
        openSeeds(screen)
        assertFalse(WORD in candidatesFor(TYPED))

        val uri = Uri.parse("content://seeds/demo.dict.yaml")
        shadowOf(screen.contentResolver).registerInputStream(uri, "$WORD\n".byteInputStream())
        views(screen).filterIsInstance<MaterialButton>().first {
            it.text.toString() == screen.getString(R.string.seed_import)
        }.performClick()
        val request = shadowOf(screen).nextStartedActivityForResult
        shadowOf(screen).receiveResult(request.intent, Activity.RESULT_OK, Intent().setData(uri))
        await { "成功导入 1 条" in dialogText() }

        assertTrue(WORD in candidatesFor(TYPED))

        views(screen).filterIsInstance<SwitchCompat>().single().isChecked = false
        assertFalse(WORD in candidatesFor(TYPED))
    }

    @Test
    fun aFilePickedForASeedDictionaryIsStillOneAfterThePageIsRebuilt() {
        val controller = Robolectric.buildActivity(DictionaryActivity::class.java).setup().visible()
        openSeeds(controller.get())
        views(controller.get()).filterIsInstance<MaterialButton>().first {
            it.text.toString() == controller.get().getString(R.string.seed_import)
        }.performClick()
        val request = shadowOf(controller.get()).nextStartedActivityForResult

        val rebuilt = controller.recreate().get()
        val uri = Uri.parse("content://seeds/rebuilt.txt")
        shadowOf(rebuilt.contentResolver).registerInputStream(uri, "$WORD\n".byteInputStream())
        rebuilt.activityResultRegistry.dispatchResult(request.requestCode, Activity.RESULT_OK, Intent().setData(uri))
        await { "成功导入 1 条" in dialogText() }

        openSeeds(rebuilt)
        assertEquals(1, views(rebuilt).filterIsInstance<SwitchCompat>().size)
    }

    private fun candidatesFor(typed: String): List<String> {
        val harness = ServiceHarness()
        harness.type(typed)
        shadowOf(Looper.getMainLooper()).idle()
        val shown = harness.candidateStrip.visibleCandidates().map { it.text }
        assertEquals(typed, true, shown.isNotEmpty())
        return shown
    }

    private fun dictionaryPage() = Robolectric.buildActivity(DictionaryActivity::class.java).setup().visible().get()

    private fun openSeeds(screen: Activity) {
        val tabs = views(screen).filterIsInstance<TabLayout>().single()
        checkNotNull(tabs.getTabAt(tabs.tabCount - 1)).select()
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun dialogText(): String {
        val dialog = ShadowDialog.getLatestDialog() as? AlertDialog
        return dialog?.findViewById<TextView>(android.R.id.message)?.text?.toString().orEmpty()
    }

    private fun await(reached: () -> Boolean) {
        for (step in 0 until WAIT_STEPS) {
            shadowOf(Looper.getMainLooper()).idle()
            if (reached()) return
            Thread.sleep(WAIT_STEP_MILLIS)
        }
        throw AssertionError("still waiting: " + dialogText())
    }

    private fun views(screen: Activity): List<View> {
        fun below(view: View): List<View> = listOf(view) +
            if (view is ViewGroup) (0 until view.childCount).flatMap { below(view.getChildAt(it)) } else emptyList()
        return below(screen.findViewById(android.R.id.content))
    }
}
