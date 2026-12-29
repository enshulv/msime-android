/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.content.Context
import app.msime.android.keyboard.KeySamples
import app.msime.android.keyboard.SoundEffect
import app.msime.android.packs.DEFAULT_SOUND
import app.msime.android.packs.PackContent
import app.msime.android.packs.PackKind
import app.msime.android.packs.PackStore
import app.msime.android.packs.SampleFile
import app.msime.android.packs.SamplePool
import app.msime.android.packs.SoundEvent
import app.msime.android.packs.SystemSamplePool
import app.msime.android.packs.soundFiles

private const val DEFAULT_VOLUME = 50
private const val FULL_VOLUME = 100f

class PackKeySounds(
    private val context: Context,
    private val sensitive: () -> Boolean,
    private val newPool: () -> SamplePool = { SystemSamplePool(context) }
) : KeySamples {
    private var loaded: Loaded? = null
    private var closed = false
    private val store by lazy { PackStore.at(context.filesDir) }
    private val sounds = Reread({ Stamp(store.chosenSound(), store.stamp(PackKind.SOUND)) }) { wanted ->
        Chosen(wanted.id, wanted.id?.let { soundFiles(store, it, SoundEffect.values().map(::event)) }.orEmpty())
    }

    private data class Stamp(val id: String?, val files: List<Triple<String, Long, Long>>)

    private class Chosen(val id: String?, val samples: Map<SoundEvent, SampleFile>)

    private class Loaded(val id: String, val pool: SamplePool, val samples: Map<SoundEvent, Int>)

    fun refresh() = readPacks(sounds::changed) { chosen -> if (chosen != null && !closed) use(chosen) }

    fun release() {
        closed = true
        unload()
    }

    private fun use(chosen: Chosen) {
        unload()
        val id = chosen.id ?: return
        if (SoundEvent.DEFAULT !in chosen.samples) return
        val pool = newPool()
        val shared = HashMap<String, Int>()
        val samples = chosen.samples.mapValues { (_, file) -> shared.getOrPut(key(file)) { pool.load(file) } }
        loaded = Loaded(id, pool, samples)
    }

    private fun unload() {
        loaded?.pool?.release()
        loaded = null
    }

    override fun play(effect: SoundEffect, volume: Int): Boolean {
        val current = loaded ?: return false
        val hidden = sensitive()
        if (hidden && current.id != DEFAULT_SOUND) return true
        val event = if (hidden) SoundEvent.DEFAULT else event(effect)
        val sample = current.samples[event] ?: current.samples.getValue(SoundEvent.DEFAULT)
        val level = (if (volume == 0) DEFAULT_VOLUME else volume) / FULL_VOLUME
        return current.pool.play(sample, level)
    }

    private fun event(effect: SoundEffect): SoundEvent = when (effect) {
        SoundEffect.STANDARD -> SoundEvent.DEFAULT
        SoundEffect.SPACE_BAR -> SoundEvent.SPACE
        SoundEffect.DELETE -> SoundEvent.BACKSPACE
        SoundEffect.RETURN -> SoundEvent.ENTER
    }

    private fun key(sample: SampleFile): String = when (sample) {
        is SampleFile.Asset -> sample.path
        is SampleFile.Stored -> sample.file.path
    }
}
