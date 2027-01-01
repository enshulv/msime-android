/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.home

import android.content.Context
import android.provider.Settings
import android.util.TypedValue
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import app.msime.android.R
import app.msime.android.packs.PackKind
import app.msime.android.packs.PackStore
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.pageToast
import app.msime.android.theme.Design
import app.msime.android.theme.DesignRows
import app.msime.android.theme.Ui
import app.msime.android.theme.designChip
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import java.io.IOException

class KeySoundChooser(private val context: Context) {
    private val store by lazy { PackStore.at(context.filesDir) }
    private val settings by lazy { SettingsStore(context) }
    private val preview by lazy { KeySoundPreview(context, store) }
    private val chips = ChipGroup(context).apply {
        isSingleSelection = true
        isSelectionRequired = true
        chipSpacingHorizontal = Ui.dp(context, Design.CHIP_GAP_DP)
        chipSpacingVertical = Ui.dp(context, Design.CHIP_TOUCH_GAP_DP)
    }
    private val muted = line(R.string.key_sound_muted, Design.SUPPORTING_SP, Design.colors(context).onSurfaceVariant)

    val view: View = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        val side = Ui.dp(context, Design.ROW_INSET_DP)
        setPadding(side, Ui.dp(context, Design.ROW_COLUMN_VERTICAL_DP), side, Ui.dp(context, BOTTOM_DP))
        addView(
            line(R.string.key_sound_tone, Design.ROW_TITLE_SP, Design.colors(context).onSurface).apply {
                isAccessibilityHeading = true
            }
        )
        addView(muted)
        addView(chips)
        addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = Unit

            override fun onViewDetachedFromWindow(v: View) = preview.release()
        })
    }

    private var offered: List<Pair<String?, String>> = emptyList()

    fun refresh() {
        val sounds = context.keySounds(store.listing().packs)
        if (sounds != offered) show(sounds)
        val chosen = sounds.indexOfFirst { it.first == store.chosenSound() }
        (chips.getChildAt(chosen) as Chip?)?.isChecked = true
        muted.visibility = if (audible()) View.GONE else View.VISIBLE
    }

    private fun show(sounds: List<Pair<String?, String>>) {
        offered = sounds
        chips.removeAllViews()
        sounds.forEach { (id, name) ->
            val chip = designChip(context, name, false) {}
            chip.id = View.generateViewId()
            chip.setOnClickListener { choose(id) }
            chips.addView(chip)
        }
    }

    private fun choose(id: String?) {
        try {
            val current = store.chosenSound()
            if (id == null) {
                current?.let { store.setEnabled(PackKind.SOUND, it, false) }
            } else if (id != current) {
                store.setEnabled(PackKind.SOUND, id, true)
            }
            preview.play(id, settings.soundVolume())
        } catch (error: IOException) {
            context.pageToast(R.string.packs_error_not_stored)
        }
        refresh()
    }

    private fun line(text: Int, size: Float, ink: Int) = TextView(context).apply {
        setText(text)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        setTextColor(ink)
        typeface = Ui.regular(context)
        includeFontPadding = false
        DesignRows.lineHeight(this, size, LINE_HEIGHT)
    }

    private fun audible(): Boolean = when (settings.soundMode()) {
        SettingsStore.FEEDBACK_ENABLED -> true
        SettingsStore.FEEDBACK_DISABLED -> false
        else -> Settings.System.getInt(context.contentResolver, Settings.System.SOUND_EFFECTS_ENABLED, 1) == 1
    }

    private companion object {
        const val BOTTOM_DP = 6f
        const val LINE_HEIGHT = 1.4f
    }
}
