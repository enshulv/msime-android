/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.packs

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import java.io.File
import java.io.IOException

private const val VOICES = 4

sealed interface SampleFile {
    class Asset(val path: String) : SampleFile

    class Stored(val file: File) : SampleFile
}

interface SamplePool {
    fun load(sample: SampleFile): Int
    fun play(sample: Int, volume: Float): Boolean
    fun release()
}

fun soundFiles(store: PackStore, id: String, events: Collection<SoundEvent>): Map<SoundEvent, SampleFile> {
    if (id in BUILT_IN_SOUNDS) {
        return events.associateWith {
            val name = if (it == SoundEvent.DEFAULT) "key" else it.id
            SampleFile.Asset("sounds/$id/$name.wav")
        }
    }
    val pack = store.installed(PackKind.SOUND).firstOrNull { it.id == id }
    val samples = (pack?.content as? PackContent.KeySounds)?.samples.orEmpty()
    val directory = store.directory(PackKind.SOUND, id)
    return samples.filterKeys(events::contains).mapValues { SampleFile.Stored(File(directory, it.value)) }
}

class SystemSamplePool(private val context: Context, onLoaded: (Int) -> Unit = {}) : SamplePool {
    private val pool = SoundPool.Builder()
        .setMaxStreams(VOICES)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        )
        .build()
        .apply { setOnLoadCompleteListener { _, sample, status -> if (status == 0) onLoaded(sample) } }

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
