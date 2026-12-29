/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.home

import android.content.Context
import android.media.AudioManager
import app.msime.android.packs.PackStore
import app.msime.android.packs.SamplePool
import app.msime.android.packs.SoundEvent
import app.msime.android.packs.SystemSamplePool
import app.msime.android.packs.soundFiles

private const val DEFAULT_VOLUME = 50
private const val FULL_VOLUME = 100f

internal class KeySoundPreview(private val context: Context, private val store: PackStore) {
    private var pool: SamplePool? = null
    private var waiting = 0
    private var volume = 0f

    fun play(id: String?, percent: Int) {
        release()
        volume = (if (percent == 0) DEFAULT_VOLUME else percent) / FULL_VOLUME
        if (id == null) {
            context.getSystemService(AudioManager::class.java)
                ?.playSoundEffect(AudioManager.FX_KEYPRESS_STANDARD, volume)
            return
        }
        val file = soundFiles(store, id, listOf(SoundEvent.DEFAULT))[SoundEvent.DEFAULT] ?: return
        val loading = SystemSamplePool(context) { loaded -> if (loaded == waiting) pool?.play(loaded, volume) }
        pool = loading
        waiting = loading.load(file)
    }

    fun release() {
        pool?.release()
        pool = null
    }
}
