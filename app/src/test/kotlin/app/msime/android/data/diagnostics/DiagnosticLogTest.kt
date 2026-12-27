package app.msime.android.data.diagnostics

import android.text.InputType
import app.msime.android.privacy.PrivacyGate
import app.msime.android.testing.permit
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DiagnosticLogTest {
    @get:Rule
    val folder = TemporaryFolder()

    private var enabled = true
    private val directory by lazy { File(folder.root, "diagnostics") }
    private val log by lazy { newLog(directory) }

    private fun newLog(at: File, limit: Long = DiagnosticLog.MAX_BYTES) = DiagnosticLog(
        at,
        { enabled },
        "app=0.1.0 sdk=34 model=Test",
        Executor { it.run() },
        { ZonedDateTime.of(2026, 3, 31, 9, 0, 0, 0, ZoneOffset.ofHours(8)) },
        limit
    )

    private fun exported(source: DiagnosticLog = log) = ByteArrayOutputStream()
        .also { source.export(it) }
        .toString("UTF-8")

    @Test
    fun switchedOffNothingIsCreated() {
        enabled = false
        log.record(DiagnosticEvent.SERVICE_STARTED)
        log.failure(DiagnosticEvent.DICTIONARY_FAILED, IllegalStateException("x"))
        log.network("feature=cloud")
        assertFalse(directory.exists())
        assertEquals("", exported())
    }

    @Test
    fun linesCarryTimeModuleNameAndNumbers() {
        log.record(DiagnosticEvent.DICTIONARY_LOADED, durationMillis = 120, count = 7, errorCode = -3, scheme = 1)
        assertEquals(
            listOf(
                "2026-03-31T09:00+08:00 app=0.1.0 sdk=34 model=Test",
                "2026-03-31T09:00+08:00 engine dictionary_loaded duration_ms=120 count=7 error=-3 scheme=1"
            ),
            exported().lines().filter { it.isNotEmpty() }
        )
    }

    @Test
    fun failuresKeepTypesAndStacksButNoMessages() {
        val secret = "nihao-marker"
        val cause = IllegalArgumentException(secret)
        log.failure(DiagnosticEvent.DICTIONARY_FAILED, IllegalStateException(secret, cause))
        val text = exported()
        assertFalse(text, secret in text)
        assertTrue(text, "java.lang.IllegalStateException" in text)
        assertTrue(text, "caused by java.lang.IllegalArgumentException" in text)
        assertTrue(text, "DiagnosticLogTest" in text)
    }

    @Test
    fun aCauseThatLoopsBackEnds() {
        val first = RuntimeException()
        val second = RuntimeException(first)
        first.initCause(second)
        log.failure(DiagnosticEvent.DICTIONARY_FAILED, first)
        assertEquals(1, exported().lines().count { it.startsWith("caused by") })
    }

    @Test
    fun anEventThatFollowsInputNeedsAPermitOfTheCurrentField() {
        val gate = PrivacyGate()
        val kept = checkNotNull(gate.permit())
        gate.onEditor(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD, 0)
        log.record(DiagnosticEvent.INPUT_STARTED)
        log.record(DiagnosticEvent.INPUT_STARTED, permit = kept)
        log.failure(DiagnosticEvent.INPUT_STARTED, IllegalStateException())
        assertFalse(directory.exists())
        log.record(DiagnosticEvent.SERVICE_STARTED)
        assertTrue("service_started" in exported())
    }

    @Test
    fun anEventThatFollowsInputIsWrittenWithAPermit() {
        log.record(DiagnosticEvent.INPUT_STARTED, scheme = 1, permit = permit)
        assertEquals("2026-03-31T09:00+08:00 ime input_started scheme=1", exported().lines()[1])
    }

    @Test
    fun aNetworkLineStaysOneBoundedLine() {
        log.network("feature=cloud status=500\nsecond " + "x".repeat(600))
        val lines = exported().lines().filter { it.isNotEmpty() }
        assertEquals(2, lines.size)
        assertTrue(lines[1], " net request feature=cloud status=500 second " in lines[1])
        assertTrue(lines[1].length < 400)
    }

    @Test
    fun oneMebibyteRollsIntoThePreviousFileAndOnlyTwoRemain() {
        val small = newLog(directory, 200)
        repeat(30) { small.record(DiagnosticEvent.SERVICE_STARTED, count = it.toLong()) }
        val files = directory.listFiles()!!.toList()
        assertEquals(2, files.size)
        assertTrue(files.all { it.length() <= 200 })
        val text = exported(small)
        assertTrue("count=29" in text)
        assertFalse("count=0\n" in text)
        val counts = Regex("count=(\\d+)").findAll(text).map { it.groupValues[1].toInt() }.toList()
        assertEquals(counts.sorted(), counts)
        assertTrue(files.all { "model=Test" in it.readText() })
    }

    @Test
    fun switchingOffKeepsTheFilesUntilTheyAreDeleted() {
        log.record(DiagnosticEvent.SERVICE_STARTED)
        enabled = false
        log.record(DiagnosticEvent.SERVICE_STOPPED)
        assertTrue("service_started" in exported())
        assertFalse("service_stopped" in exported())
        log.delete()
        assertEquals("", exported())
        enabled = true
        log.record(DiagnosticEvent.SERVICE_STARTED)
        assertTrue("model=Test" in exported())
    }

    @Test
    fun aFailedWriteIsSilent() {
        val blocked = folder.newFile("taken")
        val broken = newLog(blocked)
        broken.record(DiagnosticEvent.SERVICE_STARTED)
        broken.delete()
        assertEquals("", exported(broken))
    }

    @Test
    fun aFailureIsOnDiskWhenTheCallReturns() {
        val background = Executors.newSingleThreadExecutor()
        background.execute { Thread.sleep(200) }
        val slow = DiagnosticLog(directory, { true }, "model=Test", background, { ZonedDateTime.now() })
        slow.failure(DiagnosticEvent.DICTIONARY_FAILED, IllegalStateException())
        assertTrue("dictionary_failed" in exported(slow))
        background.shutdown()
    }

    @Test
    fun theLimitIsOneMebibyte() {
        assertEquals(1L shl 20, DiagnosticLog.MAX_BYTES)
    }
}
