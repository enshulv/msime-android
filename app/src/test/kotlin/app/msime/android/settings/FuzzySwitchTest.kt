/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.settings

import android.content.Intent
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.CompoundButton
import com.google.android.material.chip.Chip
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

private const val CHOSEN = 0b111111
private const val DEFAULT_GROUPS = 0b100000101

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN")
class FuzzySwitchTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val store get() = SettingsStore(app)

    @Before
    fun fresh() {
        store.raw().edit().clear().commit()
    }

    private fun descendants(view: View): Sequence<View> = sequence {
        yield(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) yieldAll(descendants(view.getChildAt(i)))
    }

    private fun flip() {
        val intent = Intent(app, SettingsActivity::class.java)
            .putExtra(SettingsActivity.EXTRA_DESIGN_PAGE, "fuzzy")
        val controller = Robolectric.buildActivity(SettingsActivity::class.java, intent).setup()
        shadowOf(Looper.getMainLooper()).idle()
        descendants(controller.get().window.decorView)
            .filterIsInstance<CompoundButton>()
            .first { it !is Chip }
            .toggle()
        shadowOf(Looper.getMainLooper()).idle()
        controller.pause().stop().destroy()
    }

    private fun rules() = store.getInt(SettingKeys.AndroidFuzzyRules.STORAGE, 0)

    @Test
    fun turningFuzzyPinyinOffAndOnAgainBringsBackTheChosenRules() {
        store.setInt(SettingKeys.AndroidFuzzyRules.STORAGE, CHOSEN)

        flip()
        assertEquals(0, rules())
        flip()

        assertEquals(CHOSEN, rules())
    }

    @Test
    fun theChosenRulesSurviveABackupTakenWhileFuzzyPinyinIsOff() {
        store.setInt(SettingKeys.AndroidFuzzyRules.STORAGE, CHOSEN)
        flip()
        val backup = SettingsTransfer(store, { it() }).export()
        store.raw().edit().clear().commit()

        SettingsTransfer(store, { it() }).restore(backup)
        flip()

        assertEquals(CHOSEN, rules())
    }

    @Test
    fun someoneWhoNeverChoseGetsTheThreeCommonGroups() {
        flip()

        assertEquals(DEFAULT_GROUPS, rules())
    }
}
