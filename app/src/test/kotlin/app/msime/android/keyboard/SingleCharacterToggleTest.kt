package app.msime.android.keyboard

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import app.msime.android.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-420dpi")
class SingleCharacterToggleTest {
    private val context = RuntimeEnvironment.getApplication().also { it.setTheme(R.style.Theme_Msime) }
    private val view = ExpandedCandidateView(context)
    private val asked = mutableListOf<Boolean>()

    private fun draw() {
        view.measure(
            View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
        view.draw(Canvas(Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)))
    }

    private fun segment(name: String): RectF {
        val field = ExpandedCandidateView::class.java.getDeclaredField(name).also { it.isAccessible = true }
        return field.get(view) as RectF
    }

    private fun tap(area: RectF) {
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            view.onTouchEvent(MotionEvent.obtain(0, 0, action, area.centerX(), area.centerY(), 0))
        }
    }

    @Test
    fun theSwitchOnlyExistsWhenAFilterCanApply() {
        draw()
        assertTrue(segment("allRect").isEmpty && segment("singleRect").isEmpty)
        view.singleCharacters = false
        draw()
        assertTrue(!segment("allRect").isEmpty && !segment("singleRect").isEmpty)
    }

    @Test
    fun eachSideAsksForItsOwnStateAndTheOneInUseAsksNothing() {
        view.onSingleCharacters = { asked.add(it) }
        view.singleCharacters = false
        draw()
        tap(segment("allRect"))
        tap(segment("singleRect"))
        view.singleCharacters = true
        draw()
        tap(segment("singleRect"))
        tap(segment("allRect"))
        assertEquals(listOf(true, false), asked)
    }
}
