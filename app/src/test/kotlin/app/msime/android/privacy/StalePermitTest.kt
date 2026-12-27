/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.privacy

import android.text.InputType
import app.msime.android.clipboard.ClipboardHistory
import app.msime.android.core.MsimeEngine
import app.msime.android.data.AppModeRepository
import app.msime.android.data.RecentItems
import app.msime.android.ime.allowLearning
import app.msime.android.settings.RecentItems as StoredRecents
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StalePermitTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val gate = PrivacyGate()
    private val kept = checkNotNull(gate.permit())

    @Before
    fun moveToAPasswordField() {
        gate.onEditor(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD, 0)
    }

    @Test
    fun aKeptPermitSavesNoCopyInAPasswordField() {
        ClipboardHistory(context).add(kept, "secret")
        assertEquals(emptyList<String>(), ClipboardHistory(context).entries())
    }

    @Test
    fun aKeptPermitSavesNoRecentSymbolInAPasswordField() {
        RecentItems(context).record(kept, "secret")
        StoredRecents(context).add(kept, "symbols", "secret")
        assertEquals(emptyList<String>(), RecentItems(context).list())
        assertEquals(emptyList<String>(), StoredRecents(context).list("symbols"))
    }

    @Test
    fun aKeptPermitRemembersNoApplicationLanguageInAPasswordField() {
        AppModeRepository.of(context).remember(kept, "org.example.app", true)
        assertEquals(null, AppModeRepository.of(context).english("org.example.app"))
    }

    @Test
    fun aKeptPermitLeavesLearningOffInAPasswordField() {
        MsimeEngine().use { engine ->
            engine.allowLearning(kept, true)
            assertEquals(false, engine.getOption(MsimeEngine.OPT_LEARNING))
        }
    }

    @Test
    fun aKeptPermitSavesAgainOnceAnOrdinaryFieldIsBack() {
        gate.onEditor(InputType.TYPE_CLASS_TEXT, 0)
        RecentItems(context).record(kept, "※")
        assertEquals(listOf("※"), RecentItems(context).list())
    }
}
