package app.msime.android.services.voice

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptureTest {
    private class Source(private val reads: MutableList<() -> Int>) : PcmSource {
        var released = false
        override var silenced = false

        override fun read(buffer: ByteArray): Int {
            val next = reads.removeAt(0)()
            if (next > 0) buffer.fill(next.toByte(), 0, next)
            return next
        }

        override fun release() {
            released = true
        }
    }

    private val audio = mutableListOf<ByteArray>()
    private val ends = mutableListOf<CaptureEnd>()
    private val sink = object : CaptureSink {
        override fun audio(pcm: ByteArray) {
            audio.add(pcm)
        }

        override fun ended(end: CaptureEnd) {
            ends.add(end)
        }
    }

    @Test
    fun everythingReadBeforeAStopIsDeliveredAndTheMicrophoneReleased() {
        lateinit var capture: CaptureLoop
        val source = Source(
            mutableListOf({ 4 }, {
                capture.stop()
                2
            })
        )
        capture = CaptureLoop(source, sink)
        capture.run()
        assertEquals(2, audio.size)
        assertArrayEquals(byteArrayOf(4, 4, 4, 4), audio[0])
        assertArrayEquals(byteArrayOf(2, 2), audio[1])
        assertEquals(listOf(CaptureEnd.STOPPED), ends)
        assertTrue(source.released)
    }

    @Test
    fun aCaptureStoppedBeforeItRunsNeverTouchesTheMicrophone() {
        val source = Source(mutableListOf({ 4 }))
        val capture = CaptureLoop(source, sink)
        capture.stop()
        capture.run()
        assertEquals(0, audio.size)
        assertEquals(listOf(CaptureEnd.STOPPED), ends)
    }

    @Test
    fun aMicrophoneThatFailsAfterTheStopIsNoFailure() {
        lateinit var capture: CaptureLoop
        val source = Source(
            mutableListOf({
                capture.stop()
                -3
            })
        )
        capture = CaptureLoop(source, sink)
        capture.run()
        assertEquals(listOf(CaptureEnd.STOPPED), ends)
        assertTrue(source.released)
    }

    @Test
    fun aReadErrorFails() {
        val source = Source(mutableListOf({ -3 }))
        CaptureLoop(source, sink).run()
        assertEquals(listOf(CaptureEnd.FAILED), ends)
        assertTrue(source.released)
    }

    @Test
    fun aThrowingSourceFails() {
        val source = Source(mutableListOf({ error("gone") }))
        CaptureLoop(source, sink).run()
        assertEquals(listOf(CaptureEnd.FAILED), ends)
        assertTrue(source.released)
    }

    @Test
    fun beingSilencedByTheSystemEndsAsMuted() {
        lateinit var source: Source
        source = Source(
            mutableListOf({ 4 }, {
                source.silenced = true
                4
            })
        )
        CaptureLoop(source, sink).run()
        assertEquals(1, audio.size)
        assertEquals(listOf(CaptureEnd.MUTED), ends)
    }

    @Test
    fun theCuesAreShortAndDifferent() {
        val start = cuePcm(Cue.START)
        val end = cuePcm(Cue.END)
        assertTrue(start.isNotEmpty() && start.size <= BYTES_PER_SECOND / 5)
        assertTrue(!start.contentEquals(end))
    }
}
