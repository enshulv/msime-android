/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.e2e

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.Process
import android.util.Log
import androidx.annotation.RequiresApi
import kotlin.concurrent.thread

private const val TAG = "E2eMic"
private const val RATE = 16000
private const val CHUNK_BYTES = 3200
private const val CHUNKS = 30

@RequiresApi(Build.VERSION_CODES.Q)
class MicProbeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val nonce = intent.getStringExtra("nonce") ?: ""
        val audio = context.getSystemService(AudioManager::class.java)
        if (!intent.getBooleanExtra("record", false)) {
            report(audio, nonce)
            return
        }
        val pending = goAsync()
        thread {
            try {
                record(audio, nonce)
            } finally {
                pending.finish()
            }
        }
    }

    private fun report(audio: AudioManager, nonce: String) {
        val configs = audio.activeRecordingConfigurations
        Log.i(TAG, "$nonce active=${configs.size} pid=${Process.myPid()}")
        for (config in configs) {
            Log.i(
                TAG,
                "$nonce session=${config.clientAudioSessionId} source=${config.clientAudioSource} " +
                    "silenced=${config.isClientSilenced}"
            )
        }
    }

    @SuppressLint("MissingPermission")
    private fun record(audio: AudioManager, nonce: String) {
        val recorder = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            RATE * 2
        )
        try {
            recorder.startRecording()
            val buffer = ByteArray(CHUNK_BYTES)
            repeat(CHUNKS) { recorder.read(buffer, 0, buffer.size) }
            Log.i(
                TAG,
                "$nonce own state=${recorder.recordingState} " +
                    "silenced=${recorder.activeRecordingConfiguration?.isClientSilenced}"
            )
            report(audio, nonce)
        } catch (e: IllegalStateException) {
            Log.i(TAG, "$nonce failed=$e")
        } finally {
            recorder.release()
        }
    }
}
