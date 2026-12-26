package app.msime.android.services.voice

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.sin

private const val TONE_SAMPLES = SAMPLE_RATE / 12
private const val VOLUME = 0.2

fun cuePcm(cue: Cue): ByteArray {
    val hertz = if (cue == Cue.START) 880.0 else 660.0
    val pcm = ByteArray(TONE_SAMPLES * 2)
    for (index in 0 until TONE_SAMPLES) {
        val envelope = sin(PI * index / TONE_SAMPLES)
        val value = (sin(2 * PI * hertz * index / SAMPLE_RATE) * envelope * VOLUME * Short.MAX_VALUE).toInt()
        pcm[2 * index] = value.toByte()
        pcm[2 * index + 1] = (value shr 8).toByte()
    }
    return pcm
}

class CuePlayer(private val scheduler: Scheduler) : (Cue) -> Unit {
    override fun invoke(cue: Cue) {
        try {
            val pcm = cuePcm(cue)
            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(pcm.size)
                .build()
            track.write(pcm, 0, pcm.size)
            track.play()
            scheduler.after(RELEASE_MILLIS) { track.release() }
        } catch (e: Exception) {
            return
        }
    }

    private companion object {
        const val RELEASE_MILLIS = 500L
    }
}
