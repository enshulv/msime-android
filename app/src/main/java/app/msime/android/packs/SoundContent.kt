package app.msime.android.packs

import java.io.File

private const val MOST_SAMPLES = 8
private const val LARGEST_SAMPLE = 512 * 1024
private const val LARGEST_SAMPLES = 4L * 1024 * 1024
private const val HEADER = 12
private const val WAVE_AT = 8

internal fun soundSamples(sounds: Fields, files: PackFiles): PackContent.KeySounds {
    sounds.only(*SoundEvent.values().map { it.id }.toTypedArray())
    val samples = SoundEvent.values().filter { sounds.has(it.id) }.associateWith { sounds.string(it.id) }
    sounds.check(SoundEvent.DEFAULT.id, SoundEvent.DEFAULT in samples)
    val distinct = samples.values.distinct()
    sounds.check(SoundEvent.DEFAULT.id, distinct.size <= MOST_SAMPLES)
    var total = 0L
    for (name in distinct) {
        val file = files.data(name, "wav", LARGEST_SAMPLE)
        if (!isWave(file)) refuse(PackProblem.DATA_FILE, name)
        total += file.length()
    }
    if (total > LARGEST_SAMPLES) refuse(PackProblem.DATA_FILE, "sounds")
    return PackContent.KeySounds(samples)
}

private fun isWave(file: File): Boolean {
    val header = ByteArray(HEADER)
    val read = file.inputStream().use { it.read(header) }
    return read == HEADER && String(header, 0, 4, Charsets.US_ASCII) == "RIFF" &&
        String(header, WAVE_AT, 4, Charsets.US_ASCII) == "WAVE"
}
