package app.msime.android.keyboard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import android.view.ContextThemeWrapper
import android.view.MotionEvent
import android.view.View
import app.msime.android.R
import app.msime.android.core.MsimeEngine
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

private const val WIDE = 866
private const val LOW = 174
private const val COLUMNS = 7
private const val SIDE = 56f

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w866dp-h411dp-land-mdpi")
class LandscapeExpandedTest {
    private val context: Context
        get() = ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.Theme_Msime)

    private val heard = ArrayList<String>()

    private val listener = object : ExpandedCandidateView.Listener {
        override fun onCandidateSelected(indexInAll: Int) {
            heard.add("pick $indexInAll")
        }

        override fun onCandidateLongPress(indexInAll: Int, text: String, rawX: Float, rawY: Float) = Unit

        override fun onBackspace() {
            heard.add("delete")
        }

        override fun onClose() {
            heard.add("close")
        }
    }

    private fun grid(width: Int = WIDE, height: Int = LOW) = ExpandedCandidateView(context).also {
        it.setListener(listener)
        it.setColumns(4)
        it.setCandidates(List(100) { index -> MsimeEngine.Candidate("c$index", "", "test", index) })
        it.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        it.layout(0, 0, width, it.measuredHeight)
    }

    private fun ExpandedCandidateView.tap(x: Float, y: Float) {
        draw(Canvas(Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)))
        val now = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(now, now, action, x, y, 0)
            dispatchTouchEvent(event)
            event.recycle()
        }
    }

    @Test
    fun theGridIsAsTallAsItIsAskedToBe() {
        assertEquals(LOW, grid().height)
        assertEquals(226, grid(height = 226).height)
    }

    @Test
    fun theKeysStandInAColumnOnTheRightAsAQuarterEach() {
        val grid = grid()
        val x = WIDE - 32f
        grid.tap(x, 20f)
        grid.tap(x, 65f)
        assertEquals(listOf("close", "delete"), heard)
        grid.tap(x, 150f)
        assertEquals(1, grid.currentPage)
        grid.tap(x, 108f)
        assertEquals(0, grid.currentPage)
    }

    @Test
    fun fourRowsOfSevenFillTheSpaceBetweenTheColumns() {
        val grid = grid()
        assertEquals(COLUMNS * 4, grid.pageLength)
        grid.tap(SIDE + 10f, 10f)
        grid.tap(SIDE + 10f, LOW - 10f)
        grid.tap(WIDE - 64f - 10f, 10f)
        assertEquals(listOf("pick 0", "pick ${COLUMNS * 3}", "pick ${COLUMNS - 1}"), heard)
    }

    @Test
    fun aTallerGridTakesMoreRowsToAPage() = assertEquals(COLUMNS * 5, grid(height = 226).pageLength)

    @Test
    fun theSingleCharacterToggleSitsInTheLeftColumn() {
        val grid = grid()
        val asked = ArrayList<Boolean>()
        grid.singleCharacters = false
        grid.onSingleCharacters = { asked.add(it) }
        grid.tap(SIDE / 2, 22f)
        grid.tap(SIDE / 2, 80f)
        assertEquals(listOf(true), asked)
        assertEquals(emptyList<String>(), heard)
    }

    @Test
    @Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-mdpi")
    fun theUprightGridKeepsItsHeaderAndTwentyCells() {
        val grid = grid(width = 411, height = 264)
        assertEquals(264, grid.height)
        assertEquals(20, grid.pageLength)
        grid.tap(411 - 25f, 21f)
        grid.tap(10f, 50f)
        assertEquals(listOf("close", "pick 0"), heard)
    }
}
