/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.data

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import app.msime.android.clipboard.ClipboardHistory
import app.msime.android.privacy.RecordPermit
import app.msime.android.settings.SettingsStore

class ClipboardCapture(
    private val context: Context,
    private val history: ClipboardHistory,
    private val settings: SettingsStore,
    private val permit: () -> RecordPermit?
) {
    private var clipboardManager: ClipboardManager? = null
    private var clipListener: ClipboardManager.OnPrimaryClipChangedListener? = null

    fun start(onAdded: () -> Unit) {
        val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager?
        clipboardManager = manager
        if (manager == null) return
        val listener = ClipboardManager.OnPrimaryClipChangedListener {
            try {
                if (!accepting()) return@OnPrimaryClipChangedListener
                val clip = manager.primaryClip
                if (clip != null && clip.itemCount != 0) {
                    val extras = clip.description?.extras
                    val sensitive = extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE) == true
                    if (offer(clip.getItemAt(0).coerceToText(context), sensitive)) onAdded()
                }
            } catch (ignored: Exception) {
            }
        }
        clipListener = listener
        manager.addPrimaryClipChangedListener(listener)
    }

    fun offer(text: CharSequence?, markedSensitive: Boolean = false): Boolean {
        if (markedSensitive || text == null || text.isEmpty() || !accepting()) return false
        history.add(permit() ?: return false, text.toString())
        return true
    }

    private fun accepting(): Boolean = settings.clipboardEnabled() && permit() != null

    fun stop() {
        val manager = clipboardManager
        val listener = clipListener
        if (manager != null && listener != null) {
            manager.removePrimaryClipChangedListener(listener)
        }
    }
}
