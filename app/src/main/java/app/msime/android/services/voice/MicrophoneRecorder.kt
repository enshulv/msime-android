package app.msime.android.services.voice

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioRecordingConfiguration
import android.media.MediaRecorder
import java.util.concurrent.Executor

private class MicrophoneSource(private val record: AudioRecord) : PcmSource {
    @Volatile
    override var silenced = false
        private set

    private val watcher = object : AudioManager.AudioRecordingCallback() {
        override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>) {
            silenced = record.activeRecordingConfiguration?.isClientSilenced == true
        }
    }

    init {
        record.registerAudioRecordingCallback(Executor { it.run() }, watcher)
    }

    override fun read(buffer: ByteArray): Int = record.read(buffer, 0, buffer.size)

    override fun release() {
        record.unregisterAudioRecordingCallback(watcher)
        record.release()
    }
}

class MicrophoneRecorder : Recorder {
    @SuppressLint("MissingPermission")
    override fun start(sink: CaptureSink): Capture? {
        val record = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                BYTES_PER_SECOND
            )
        } catch (e: Exception) {
            return null
        }
        try {
            record.startRecording()
        } catch (e: IllegalStateException) {
            record.release()
            return null
        }
        if (record.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
            record.release()
            return null
        }
        val loop = CaptureLoop(MicrophoneSource(record), sink)
        Thread(loop, "msime-voice").start()
        return loop
    }
}
