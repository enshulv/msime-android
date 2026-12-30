package app.msime.android.keyboard

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import app.msime.android.R
import app.msime.android.core.MsimeEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

private const val WIDTH = 411
private const val HEIGHT = 264
private const val ROW = (HEIGHT - 43) / 5f
private const val GRID_TOP = 43f

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-mdpi")
class SingleCharacterScrollTest {
    private val context = RuntimeEnvironment.getApplication().also { it.setTheme(R.style.Theme_Msime) }
    private val picked = mutableListOf<Int>()
    private val view = ExpandedCandidateView(context)

    init {
        view.setListener(object : ExpandedCandidateView.Listener {
            override fun onCandidateSelected(indexInAll: Int) {
                picked.add(indexInAll)
            }

            override fun onCandidateLongPress(indexInAll: Int, text: String, rawX: Float, rawY: Float) = Unit
            override fun onBackspace() = Unit
            override fun onClose() = Unit
        })
        view.setColumns(4)
        view.singleCharacters = true
        view.setCandidates(characters(200))
        view.measure(
            View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(HEIGHT, View.MeasureSpec.EXACTLY)
        )
        view.layout(0, 0, WIDTH, HEIGHT)
        draw()
    }

    private fun characters(count: Int) =
        List(count) { MsimeEngine.Candidate((0x4E00 + it).toChar().toString(), "", "test", 1) }

    private fun draw() = view.draw(Canvas(Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)))

    private fun touch(action: Int, y: Float, at: Long) {
        val event = MotionEvent.obtain(at, at, action, 50f, y, 0)
        view.onTouchEvent(event)
        event.recycle()
    }

    private fun tap(y: Float) {
        val now = SystemClock.uptimeMillis()
        touch(MotionEvent.ACTION_DOWN, y, now)
        touch(MotionEvent.ACTION_UP, y, now)
        draw()
    }

    private fun dragUp(distance: Float) {
        val from = HEIGHT - 10f
        var now = SystemClock.uptimeMillis()
        touch(MotionEvent.ACTION_DOWN, from, now)
        for (step in 1..4) {
            now += 200
            touch(MotionEvent.ACTION_MOVE, from - distance * step / 4, now)
        }
        now += 1000
        touch(MotionEvent.ACTION_MOVE, from - distance, now)
        touch(MotionEvent.ACTION_UP, from - distance, now)
        draw()
    }

    @Test
    fun draggingScrollsByRowsWithoutPickingAndTheTapAfterItPicksWhatIsThere() {
        tap(GRID_TOP + ROW / 2)
        assertEquals(listOf(0), picked)
        dragUp(ROW * 3 + view.resources.displayMetrics.density * 18)
        assertEquals(listOf(0), picked)
        tap(GRID_TOP + ROW / 2)
        assertTrue(picked.toString(), picked.last() in listOf(12, 16))
    }

    private fun slideUp(distance: Float) {
        val now = SystemClock.uptimeMillis()
        val from = GRID_TOP + ROW / 2
        listOf(
            Triple(MotionEvent.ACTION_DOWN, from, now),
            Triple(MotionEvent.ACTION_MOVE, from - distance, now + 100),
            Triple(MotionEvent.ACTION_UP, from - distance, now + 400)
        ).forEach { (action, y, at) ->
            val event = MotionEvent.obtain(now, at, action, 50f, y, 0)
            view.onTouchEvent(event)
            event.recycle()
        }
    }

    @Test
    fun aSlowPressThatStaysWithinEighteenDpPicksTheCellItStartedOn() {
        slideUp(17f)

        assertEquals(listOf(0), picked)
    }

    @Test
    fun aPressThatGoesPastEighteenDpScrollsAndPicksNothing() {
        slideUp(19f)

        assertEquals(emptyList<Int>(), picked)
    }

    private fun pressThenReplace(next: (List<MsimeEngine.Candidate>) -> List<MsimeEngine.Candidate>) {
        val now = SystemClock.uptimeMillis()
        touch(MotionEvent.ACTION_DOWN, GRID_TOP + ROW / 2, now)
        view.setCandidates(next(characters(200)))
        draw()
        touch(MotionEvent.ACTION_UP, GRID_TOP + ROW / 2, now)
    }

    @Test
    fun aCharacterThatMovesWhileItIsHeldIsStillTheOnePicked() {
        pressThenReplace { it.reversed() }

        assertEquals(listOf(199), picked)
    }

    @Test
    fun aCharacterThatLeavesWhileItIsHeldPicksNothing() {
        pressThenReplace { it.drop(1) }

        assertEquals(emptyList<Int>(), picked)
    }

    @Test
    fun aNewListStartsFromTheTop() {
        dragUp(ROW * 4)
        view.setCandidates(characters(150))
        draw()
        tap(GRID_TOP + ROW / 2)
        assertEquals(listOf(0), picked)
    }

    @Test
    fun thePageKeysStillTurnAScreenAtATime() {
        val next = ExpandedCandidateView::class.java.getDeclaredField("nextRect").also { it.isAccessible = true }
        val area = next.get(view) as android.graphics.RectF
        val now = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(now, now, action, area.centerX(), area.centerY(), 0)
            view.onTouchEvent(event)
            event.recycle()
        }
        draw()
        assertEquals(1, view.currentPage)
        tap(GRID_TOP + ROW / 2)
        assertEquals(listOf(20), picked)
    }
}
