package app.msime.android.handwriting

import app.msime.android.handwriting.PointerTool.FINGER
import app.msime.android.handwriting.PointerTool.STYLUS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class InkRecorderTest {
    private val recorder = InkRecorder().also { it.resize(100f, 100f) }

    private fun xs(stroke: Stroke?) = stroke?.map { it.x.toInt() }

    @Test
    fun aStrokeFollowsOnlyThePointerThatStartedIt() {
        recorder.down(1, FINGER, 10f, 10f, 0)
        recorder.down(2, FINGER, 50f, 50f, 1)
        recorder.move(2, 60f, 60f, 2)
        recorder.move(1, 20f, 10f, 3)
        assertNull(recorder.up(2, 4))
        assertEquals(listOf(10, 20), xs(recorder.up(1, 5)))
    }

    @Test
    fun aTapIsAStroke() {
        recorder.down(1, FINGER, 10f, 10f, 0)
        assertEquals(listOf(10), xs(recorder.up(1, 1)))
    }

    @Test
    fun coordinatesAreClampedToTheCanvas() {
        recorder.down(1, FINGER, -5f, 10f, 0)
        recorder.move(1, 500f, 900f, 1)
        val stroke = recorder.up(1, 2)!!
        assertEquals(listOf(0f to 10f, 100f to 100f), stroke.map { it.x to it.y })
    }

    @Test
    fun aCancelledTouchLeavesNoStroke() {
        recorder.down(1, FINGER, 10f, 10f, 0)
        recorder.cancel(1, 1)
        assertNull(recorder.active)
        assertNull(recorder.up(1, 2))
    }

    @Test
    fun fingersAreIgnoredWhileTheStylusTouchesAndForHalfASecondAfter() {
        recorder.down(1, STYLUS, 10f, 10f, 1000)
        recorder.down(2, FINGER, 50f, 50f, 1001)
        assertEquals(listOf(10), xs(recorder.up(1, 1100)))
        recorder.down(3, FINGER, 50f, 50f, 1599)
        assertNull(recorder.active)
        recorder.down(4, FINGER, 50f, 50f, 1600)
        assertEquals(listOf(50), xs(recorder.up(4, 1700)))
    }

    @Test
    fun theStylusDisplacesAFingerAlreadyOnTheCanvas() {
        recorder.down(1, FINGER, 50f, 50f, 0)
        recorder.down(2, STYLUS, 10f, 10f, 5)
        assertNull(recorder.up(1, 6))
        assertEquals(listOf(10), xs(recorder.up(2, 7)))
    }

    @Test
    fun aStylusIsNotBlockedByItsOwnRecentStroke() {
        recorder.down(1, STYLUS, 10f, 10f, 0)
        recorder.up(1, 10)
        recorder.down(1, STYLUS, 20f, 20f, 11)
        assertEquals(listOf(20), xs(recorder.up(1, 12)))
    }

    @Test
    fun aCancelledStylusStrokeStillShieldsAgainstThePalm() {
        recorder.down(1, STYLUS, 10f, 10f, 0)
        recorder.cancel(1, 100)
        recorder.down(2, FINGER, 50f, 50f, 200)
        assertNull(recorder.active)
    }
}
