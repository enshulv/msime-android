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

private class MicrophoneSource : PcmSource {
    @Volatile
    override var silenced = false
        private set

    private var record: AudioRecord? = null
    private var stopWatching: () -> Unit = {}

    override fun read(buffer: ByteArray): Int =
        record?.read(buffer, 0, buffer.size) ?: AudioRecord.ERROR_INVALID_OPERATION

    override fun release() {
        stopWatching()
        record?.release()
    }

    @SuppressLint("MissingPermission")
    override fun open(): Boolean {
        val opening = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            BYTES_PER_SECOND
        )
        record = opening
        opening.startRecording()
        if (opening.recordingState != AudioRecord.RECORDSTATE_RECORDING) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) stopWatching = watchSilencing(opening) { silenced = it }
        return true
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
    override fun start(sink: CaptureSink): Capture {
        val loop = CaptureLoop(MicrophoneSource(), sink)
        Thread(loop, "msime-voice").start()
        return loop
    }
}
