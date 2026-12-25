package app.msime.android.handwriting

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ZinniaStrokesTest {
    private fun prepare(vararg strokes: Stroke) = prepareForZinnia(Ink(strokes.toList(), 4000f, 4000f))

    private fun pairs(points: IntArray) = points.toList().chunked(2).map { it[0] to it[1] }

    @Test
    fun theInkIsScaledToFourFifthsOfTheSquareAndCentred() {
        val prepared = prepare(stroke(1000 to 2000, 1200 to 2000), stroke(1100 to 2000, 1100 to 2100))!!
        assertEquals(listOf(2, 2), prepared.strokeSizes.toList())
        assertEquals(listOf(100 to 300, 900 to 300, 500 to 300, 500 to 700), pairs(prepared.points))
    }

    @Test
    fun aSingleDotLandsInTheMiddle() {
        assertEquals(listOf(500 to 500), pairs(prepare(stroke(7 to 9))!!.points))
    }

    @Test
    fun longStrokesAreThinnedEvenlyKeepingBothEnds() {
        val long = (0..2000).map { InkPoint(it.toFloat(), 0f, 0) }
        val prepared = prepare(long)!!
        assertEquals(listOf(512), prepared.strokeSizes.toList())
        val points = pairs(prepared.points)
        assertEquals(100 to 500, points.first())
        assertEquals(900 to 500, points.last())
        val gaps = points.zipWithNext { a, b -> b.first - a.first }
        assertEquals(listOf(1, 2), gaps.distinct().sorted())
    }

    @Test
    fun sixtyFourStrokesAreAcceptedAndOneMoreIsNot() {
        val dot = stroke(1 to 1)
        assertEquals(64, prepare(*Array(64) { dot })!!.strokeSizes.size)
        assertNull(prepare(*Array(65) { dot }))
    }
}
