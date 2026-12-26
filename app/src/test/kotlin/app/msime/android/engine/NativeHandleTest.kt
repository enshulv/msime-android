package app.msime.android.engine

import app.msime.android.core.MsimeEngine
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NativeHandleTest {
    private fun startsAndWaits(call: () -> Unit): Pair<Thread, CountDownLatch> {
        val started = CountDownLatch(1)
        val finished = CountDownLatch(1)
        val other = thread {
            started.countDown()
            call()
            finished.countDown()
        }
        started.await()
        return other to finished
    }

    @Test
    fun aSecondCallerWaitsWhileThePointerIsInUse() {
        val handle = NativeHandle(7)
        val finished = handle.use {
            val (_, done) = startsAndWaits { handle.use { } }
            assertFalse(done.await(WAIT_MILLIS, TimeUnit.MILLISECONDS))
            done
        }
        assertTrue(finished.await(WAIT_MILLIS, TimeUnit.MILLISECONDS))
    }

    @Test
    fun releaseDestroysOnceAndLeavesNoPointerBehind() {
        val handle = NativeHandle(7)
        val destroyed = mutableListOf<Long>()
        handle.release { destroyed.add(it) }
        handle.release { destroyed.add(it) }
        assertEquals(listOf(7L), destroyed)
        assertEquals(0L, handle.use { it })
    }

    @Test
    fun aTakenPointerIsNoLongerDestroyedHere() {
        val handle = NativeHandle(7)
        assertEquals(7L, handle.take())
        handle.release { throw AssertionError("destroyed $it") }
        assertEquals(0L, handle.take())
    }

    @Test
    fun aClosedEngineStillAnswersWithoutASession() {
        val engine = MsimeEngine()
        engine.close()
        engine.close()
        assertEquals("", engine.raw())
        assertEquals(emptyList<MsimeEngine.Candidate>(), engine.candidates())
        engine.setScheme(EngineScheme.NINE_KEY)
    }

    private companion object {
        const val WAIT_MILLIS = 500L
    }
}
