/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.settings.ui

import android.content.Context
import android.content.Intent
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import app.msime.android.R
import app.msime.android.settings.SettingCatalog
import app.msime.android.settings.SettingControl
import app.msime.android.settings.SettingEntry
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsActivity
import app.msime.android.settings.SettingsStore
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

private const val WUBI = 2
private const val LINEAR = 3

private val TYPO_CHIPS = mapOf(
    SettingKeys.QuanpinAutocorrectTransposition.KEY to R.string.design_typo_swap,
    SettingKeys.QuanpinAutocorrectNeighbor.KEY to R.string.design_typo_neighbor,
    SettingKeys.QuanpinAutocorrectDeletion.KEY to R.string.design_typo_deletion,
    SettingKeys.QuanpinAutocorrectInsertion.KEY to R.string.design_typo_insertion
)

private val MODE_ROWS = HelpcodeRows.shuangpin.filterIsInstance<ModeRow>()
    .flatMap { row -> row.keys.map { it to row.keys.first() } }
    .toMap()

private val DRAWN_AS_THEIR_CHOICES = setOf(
    SettingKeys.InputMode.KEY,
    SettingKeys.InputSchema.KEY,
    SettingKeys.InputShuangpinSchema.KEY,
    SettingKeys.AndroidFuzzyRules.KEY
)

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN")
class DesignPagesReachTest {
    private val app: Context = RuntimeEnvironment.getApplication()

    private class Drawn(val tags: Set<String>, val texts: Set<String>)

    private fun seen(view: View): Sequence<View> = sequence {
        if (view.visibility != View.VISIBLE) return@sequence
        yield(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) yieldAll(seen(view.getChildAt(i)))
    }

    private fun open(page: DesignPage, anchor: String?): Drawn {
        val intent = Intent(app, SettingsActivity::class.java)
            .putExtra(SettingsActivity.EXTRA_DESIGN_PAGE, page.id)
        if (anchor != null) intent.putExtra(SettingsActivity.EXTRA_ANCHOR, anchor)
        val controller = Robolectric.buildActivity(SettingsActivity::class.java, intent).setup()
        shadowOf(Looper.getMainLooper()).idle()
        val views = seen(controller.get().findViewById(R.id.settings_content)).toList()
        val drawn = Drawn(
            views.mapNotNull { it.tag as? String }.toSet(),
            views.filterIsInstance<TextView>().map { it.text.toString() }.toSet()
        )
        controller.pause().stop().destroy()
        return drawn
    }

    private fun Drawn.shows(entry: SettingEntry): Boolean {
        TYPO_CHIPS[entry.key]?.let { return app.getString(it) in texts }
        if (entry.key !in DRAWN_AS_THEIR_CHOICES) return (MODE_ROWS[entry.key] ?: entry.key) in tags
        val labels = when (val control = entry.control) {
            is SettingControl.Choice -> control.labels
            is SettingControl.Flags -> control.labels
            else -> emptyList()
        }
        return labels.isNotEmpty() && texts.containsAll(labels)
    }

    @Test
    fun everySettingAndEntryWithAPageIsDrawnOnTheNewPageThatOwnsIt() {
        SettingsStore(app).raw().edit().clear().commit()
        SettingsStore(app).setInt(SettingKeys.InputSchema.STORAGE, WUBI)
        SettingsStore(app).setInt(SettingKeys.FrequencyAdjustmentMode.STORAGE, LINEAR)
        SettingsStore(app).setString(SettingKeys.VoiceInputAsrProvider.STORAGE, "openai")
        val plain = mutableMapOf<String, Drawn>()
        fun drawn(page: DesignPage, anchor: String, found: Drawn.() -> Boolean): Boolean =
            plain.getOrPut(page.id) { open(page, null) }.found() || open(page, anchor).found()
        val missing = mutableListOf<String>()

        for (entry in SettingCatalog.entries) {
            if (entry.page == null) continue
            val page = DesignPages.pageOfKey(entry.key)
            if (page == null || !drawn(page, entry.key) { shows(entry) }) missing.add(entry.key)
        }
        for (entry in ExternalEntries.load(app)) {
            val anchor = entry.item.anchor
            val page = DesignPages.pageOfExternal(anchor)
            if (page != null && page.kind == DesignKind.OPEN && page.target == anchor) continue
            if (page == null || !drawn(page, anchor) { entry.item.title in texts }) missing.add(anchor)
        }

        assertEquals(emptyList<String>(), missing)
    }
}
