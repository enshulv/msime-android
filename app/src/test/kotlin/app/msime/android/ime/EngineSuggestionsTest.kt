package app.msime.android.ime

import app.msime.android.core.MsimeEngine
import app.msime.android.data.BundledDictionaries
import app.msime.android.engine.EngineScheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class EngineSuggestionsTest {
    private val context = RuntimeEnvironment.getApplication()
    private val engine = MsimeEngine()
    private var changes = 0
    private var busy = false
    private val sink = EngineSuggestionSink({ engine }, { busy }, { changes++ })

    @Before
    fun load() {
        BundledDictionaries.open(engine, context)
        engine.setScheme(EngineScheme.QUANPIN)
    }

    @After
    fun close() {
        engine.close()
    }

    private fun type(text: String) = text.forEach { engine.inputLetter(it) }

    private fun snapshot() = engine.snapshot(EngineScheme.QUANPIN, MsimeEngine.MODE_CHINESE)

    private fun texts() = engine.candidates().map { it.text }

    @Test
    fun theSnapshotDescribesTheCompositionAndIsAbsentWhenNotComposing() {
        assertNull(snapshot())
        type("nihao")
        val taken = requireNotNull(snapshot())
        assertEquals("nihao", taken.raw)
        assertEquals(engine.compositionVersion(), taken.version)
        assertEquals(listOf("ni", "hao"), taken.syllables.map { it.text })
        assertEquals("ni'hao", RequestRules.cloudText(taken))
    }

    @Test
    fun aSubmittedWordIsListedAfterTheFirstCandidate() {
        type("nihao")
        val first = texts().first()
        sink.submit(engine.compositionVersion(), "cloud", "测试云词", "☁️", MsimeEngine.PLACEMENT_SECOND)
        assertEquals(listOf(first, "测试云词"), texts().take(2))
        assertEquals("☁️", engine.candidates()[1].annotation)
        assertEquals(1, changes)
    }

    @Test
    fun aStaleWordIsNotListedAndAsksForNoRedraw() {
        type("nihao")
        val old = engine.compositionVersion()
        type("a")
        sink.submit(old, "cloud", "过期", "", MsimeEngine.PLACEMENT_SECOND)
        assertTrue("过期" !in texts())
        assertEquals(0, changes)
    }

    @Test
    fun thePromotedWordMovesToThirdPlaceAmongThePool() {
        type("shi")
        val before = texts().take(4)
        sink.promote(engine.compositionVersion(), before[3], before)
        assertEquals(listOf(before[0], before[1], before[3], before[2]), texts().take(4))
        assertEquals("Jev", engine.candidates()[2].annotation)
        assertEquals(1, changes)
    }

    @Test
    fun theSinkReportsCandidatesWithTheirSourcesAndWhetherTheUserIsBrowsing() {
        type("nihao")
        assertEquals(texts(), sink.candidates().map { it.text })
        assertTrue(sink.candidates().all { it.source.isNotEmpty() })
        assertTrue(!sink.busy())
        busy = true
        assertTrue(sink.busy())
    }
}
