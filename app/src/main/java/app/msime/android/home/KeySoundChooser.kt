/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.home

import android.content.Context
import android.provider.Settings
import android.view.ContextThemeWrapper
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import app.msime.android.R
import app.msime.android.packs.PackKind
import app.msime.android.packs.PackStore
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.pageToast
import app.msime.android.theme.Ui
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
    }
    private val muted = TextView(context).apply {
        setText(R.string.key_sound_muted)
        textSize = 12f
        typeface = Ui.regular(context)
    }

    val view: View = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        val side = Ui.dp(context, SIDE_DP)
        setPadding(side, Ui.dp(context, GAP_DP), side, Ui.dp(context, GAP_DP))
        addView(
            TextView(context).apply {
                setText(R.string.key_sound_tone)
                textSize = 16f
                typeface = Ui.regular(context)
                isAccessibilityHeading = true
            }
        )
        addView(chips)
        addView(muted)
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
        val styled = ContextThemeWrapper(context, com.google.android.material.R.style.Widget_Material3_Chip_Filter)
        sounds.forEach { (id, name) ->
            val chip = Chip(styled, null, com.google.android.material.R.attr.chipStyle)
            chip.id = View.generateViewId()
            chip.text = name
            chip.isCheckable = true
            chip.setEnsureMinTouchTargetSize(true)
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

    private fun audible(): Boolean = when (settings.soundMode()) {
        SettingsStore.FEEDBACK_ENABLED -> true
        SettingsStore.FEEDBACK_DISABLED -> false
        else -> Settings.System.getInt(context.contentResolver, Settings.System.SOUND_EFFECTS_ENABLED, 1) == 1
    }

    private companion object {
        const val SIDE_DP = 0f
        const val GAP_DP = 8f
    }
}
