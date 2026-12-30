package app.msime.android.services.voice

import android.media.AudioRecord
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements

@Implements(AudioRecord::class)
class TakenMicrophone {
    @Implementation
    fun startRecording() {
        startedOn.complete(Thread.currentThread())
        error("taken")
    }

    @Implementation
    fun release() {
        released.incrementAndGet()
    }

    companion object {
        val startedOn = CompletableFuture<Thread>()
        val released = AtomicInteger()
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], shadows = [TakenMicrophone::class])
class MicrophoneRecorderTest {
    private val ended = CompletableFuture<CaptureEnd>()
    private val sink = object : CaptureSink {
        override fun audio(pcm: ByteArray) = Unit

        override fun ended(end: CaptureEnd) {
            ended.complete(end)
        }
    }

    @Test
    fun theCallerDoesNotWaitForTheMicrophoneAndATakenOneIsReleasedOnce() {
        MicrophoneRecorder().start(sink)

        assertNotEquals(Thread.currentThread(), TakenMicrophone.startedOn.get(5, TimeUnit.SECONDS))
        assertEquals(CaptureEnd.FAILED, ended.get(5, TimeUnit.SECONDS))
        assertEquals(1, TakenMicrophone.released.get())
    }
}
