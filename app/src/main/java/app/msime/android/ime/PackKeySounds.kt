/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import app.msime.android.keyboard.KeySamples
import app.msime.android.keyboard.SoundEffect
import app.msime.android.packs.BUILT_IN_SOUNDS
import app.msime.android.packs.DEFAULT_SOUND
import app.msime.android.packs.PackContent
import app.msime.android.packs.PackKind
import app.msime.android.packs.PackStore
import app.msime.android.packs.SoundEvent
import java.io.File
import java.io.IOException

private const val VOICES = 4
private const val DEFAULT_VOLUME = 50
private const val FULL_VOLUME = 100f

sealed interface SampleFile {
    class Asset(val path: String) : SampleFile

    class Stored(val file: File) : SampleFile
}

interface SamplePool {
    fun load(sample: SampleFile): Int
    fun play(sample: Int, volume: Float): Boolean
    fun release()
}

class PackKeySounds(
    private val context: Context,
    private val sensitive: () -> Boolean,
    private val newPool: () -> SamplePool = { SystemSamplePool(context) }
) : KeySamples {
    private var loaded: Loaded? = null
    private var closed = false
    private var sent: Stamp? = null

    private data class Stamp(val id: String?, val files: List<Triple<String, Long, Long>>)

    private class Chosen(val id: String?, val samples: Map<SoundEvent, SampleFile>)

    private class Loaded(val id: String, val pool: SamplePool, val samples: Map<SoundEvent, Int>)

    fun refresh() = readPacks(::changed) { chosen -> if (chosen != null && !closed) use(chosen) }

    fun release() {
        closed = true
        unload()
    }

    private fun changed(): Chosen? {
        val store = PackStore.at(context.filesDir)
        val wanted = Stamp(store.chosenSound(), store.stamp(PackKind.SOUND))
        if (wanted == sent) return null
        val id = wanted.id
        return Chosen(id, id?.let { samples(store, it) }.orEmpty()).also { sent = wanted }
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

    private fun samples(store: PackStore, id: String): Map<SoundEvent, SampleFile> {
        val played = SoundEffect.values().map(::event)
        if (id in BUILT_IN_SOUNDS) {
            return played.associateWith {
                val name = if (it == SoundEvent.DEFAULT) "key" else it.id
                SampleFile.Asset("sounds/$id/$name.wav")
            }
        }
        val pack = store.installed(PackKind.SOUND).firstOrNull { it.id == id }
        val samples = (pack?.content as? PackContent.KeySounds)?.samples.orEmpty()
        val directory = store.directory(PackKind.SOUND, id)
        return samples.filterKeys(played::contains).mapValues { SampleFile.Stored(File(directory, it.value)) }
    }
}

private class SystemSamplePool(private val context: Context) : SamplePool {
    private val pool = SoundPool.Builder()
        .setMaxStreams(VOICES)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        )
        .build()

    override fun load(sample: SampleFile): Int = try {
        when (sample) {
            is SampleFile.Asset -> context.assets.openFd(sample.path).use { pool.load(it, 1) }
            is SampleFile.Stored -> pool.load(sample.file.path, 1)
        }
    } catch (e: IOException) {
        0
    } catch (e: RuntimeException) {
        0
    }

    override fun play(sample: Int, volume: Float): Boolean = pool.play(sample, volume, volume, 0, 0, 1f) != 0

    override fun release() = pool.release()
}
