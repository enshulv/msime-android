package app.msime.android.services.voice

import android.media.AudioRecord
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAudioRecord

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MicrophoneRecorderTest {
    private val ended = CompletableFuture<CaptureEnd>()
    private val sink = object : CaptureSink {
        override fun audio(pcm: ByteArray) = Unit

        override fun ended(end: CaptureEnd) {
            ended.complete(end)
        }
    }

    @Test
    fun theCallerDoesNotWaitForTheMicrophoneToOpenAndItIsReleasedAfterAnError() {
        val opened = CompletableFuture<Pair<Thread, AudioRecord>>()
        ShadowAudioRecord.setSourceProvider { record ->
            opened.complete(Thread.currentThread() to record)
            object : ShadowAudioRecord.AudioRecordSource {
                override fun readInByteArray(data: ByteArray, offset: Int, size: Int, blocking: Boolean) = -1
            }
        }

        MicrophoneRecorder().start(sink)

        val (thread, record) = opened.get(5, TimeUnit.SECONDS)
        assertNotEquals(Thread.currentThread(), thread)
        assertEquals(CaptureEnd.FAILED, ended.get(5, TimeUnit.SECONDS))
        assertEquals(AudioRecord.STATE_UNINITIALIZED, record.state)
    }
}
