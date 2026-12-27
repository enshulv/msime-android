package app.msime.android.services.voice

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioRecordingConfiguration
import android.media.MediaRecorder
import android.os.Build
import androidx.annotation.RequiresApi
import java.util.concurrent.Executor

private class MicrophoneSource(private val record: AudioRecord) : PcmSource {
    @Volatile
    override var silenced = false
        private set

    private val stopWatching: () -> Unit =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) watchSilencing(record) { silenced = it } else ({})

    override fun read(buffer: ByteArray): Int = record.read(buffer, 0, buffer.size)

    override fun release() {
        stopWatching()
        record.release()
    }
}

@RequiresApi(Build.VERSION_CODES.Q)
private fun watchSilencing(record: AudioRecord, report: (Boolean) -> Unit): () -> Unit {
    val watcher = object : AudioManager.AudioRecordingCallback() {
        override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>) {
            report(record.activeRecordingConfiguration?.isClientSilenced == true)
        }
    }
    record.registerAudioRecordingCallback(Executor { it.run() }, watcher)
    return { record.unregisterAudioRecordingCallback(watcher) }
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
