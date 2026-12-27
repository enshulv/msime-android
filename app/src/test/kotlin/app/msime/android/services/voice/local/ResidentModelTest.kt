package app.msime.android.services.voice.local

import app.msime.android.services.voice.FakeScheduler
import java.io.File
import java.util.concurrent.Executor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

private const val THREE_MINUTES = 180_000L

class ResidentModelTest {
    private val runtime = FakeRuntime()
    private val scheduler = FakeScheduler()
    private val resident = ResidentModel(runtime, Executor { it.run() }, scheduler)

    private fun request(model: LocalAsrModel = LocalAsrModel.STREAMING, language: String = "auto") =
        LoadRequest(model, File(model.id), null, 2, language)

    private fun closed(index: Int): Boolean = when (val model = runtime.models[index]) {
        is FakeStreamingModel -> model.closed
        is FakeSentenceModel -> model.closed
        else -> false
    }

    @Test
    fun theSameRequestReusesTheLoadedModel() {
        val first = resident.acquire(request())
        resident.release()
        val second = resident.acquire(request())

        assertSame(first, second)
        assertEquals(1, runtime.requests.size)
    }

    @Test
    fun onlyOneModelStaysLoaded() {
        resident.acquire(request())
        resident.release()
        resident.acquire(request(LocalAsrModel.SENSE_VOICE))

        assertTrue(closed(0))
        assertFalse(closed(1))
    }

    @Test
    fun anIdleModelIsReleasedAfterThreeMinutes() {
        resident.acquire(request())
        resident.release()
        scheduler.advance(THREE_MINUTES - 1)
        assertFalse(closed(0))

        scheduler.advance(1)

        assertTrue(closed(0))
    }

    @Test
    fun usingItAgainRestartsTheIdleClock() {
        resident.acquire(request())
        resident.release()
        scheduler.advance(THREE_MINUTES - 1)
        resident.acquire(request())
        scheduler.advance(THREE_MINUTES)
        assertFalse(closed(0))

        resident.release()
        scheduler.advance(THREE_MINUTES - 1)

        assertFalse(closed(0))
    }

    @Test
    fun tightMemoryReleasesAnIdleModelAtOnce() {
        resident.acquire(request())
        resident.release()

        resident.memoryTight()

        assertTrue(closed(0))
    }

    @Test
    fun tightMemoryDuringARecordingWaitsForItToEnd() {
        resident.acquire(request())
        resident.memoryTight()
        assertFalse(closed(0))

        resident.release()

        assertTrue(closed(0))
    }

    @Test
    fun theModelIsReleasedOnlyWhenEveryRecordingHasEnded() {
        resident.acquire(request())
        resident.acquire(request())
        resident.memoryTight()
        resident.release()
        assertFalse(closed(0))

        resident.release()

        assertTrue(closed(0))
    }

    @Test
    fun closingReleasesTheModel() {
        resident.acquire(request())
        resident.release()

        resident.close()

        assertTrue(closed(0))
    }

    @Test
    fun aFailedLoadLeavesNothingResident() {
        runtime.broken = true
        assertTrue(runCatching { resident.acquire(request()) }.isFailure)
        runtime.broken = false

        resident.acquire(request())

        assertEquals(1, runtime.models.size)
    }
}
