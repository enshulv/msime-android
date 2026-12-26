package app.msime.android.keyboard

import android.graphics.RectF
import android.view.LayoutInflater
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
class ColumnFrameTest {
    private val context = RuntimeEnvironment.getApplication().also { it.setTheme(R.style.Theme_Msime) }
    private val root = LayoutInflater.from(context).inflate(R.layout.ime_input, null)
    private val frame: ColumnFrame = root.findViewById(R.id.keyboard_column)
    private val keyboard: KeyboardView = root.findViewById(R.id.keyboard_view)
    private val column: ReadingColumn = root.findViewById(R.id.reading_column)

    private fun lay() {
        frame.measure(
            View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        frame.layout(0, 0, frame.measuredWidth, frame.measuredHeight)
    }

    private fun leftmostKey(): Float {
        val field = KeyboardView::class.java.getDeclaredField("keyRects").also { it.isAccessible = true }
        return (field.get(keyboard) as List<*>).flatMap { it as List<*> }.minOf { (it as RectF).left }
    }

    @Test
    fun theColumnTakesItsWidthFromTheKeysAndNotFromTheHeight() {
        keyboard.setLayout(KeyboardLayout.NINE_KEY)
        lay()
        val height = frame.measuredHeight
        assertTrue(leftmostKey() < 150f)
        frame.showsColumn = true
        lay()
        assertEquals(height, frame.measuredHeight)
        assertEquals(150, column.width)
        assertEquals(height, column.height)
        assertTrue(leftmostKey() >= 150f)
    }

    @Test
    fun aHiddenKeyboardTakesTheColumnWithIt() {
        keyboard.setLayout(KeyboardLayout.NINE_KEY)
        frame.showsColumn = true
        keyboard.visibility = View.GONE
        lay()
        assertEquals(0, frame.measuredHeight)
    }

    @Test
    fun pickingAnItemReportsItsPosition() {
        val picked = mutableListOf<Int>()
        column.onPick = { picked.add(it) }
        column.show(listOf(ReadingColumn.Item("ni", "ni"), ReadingColumn.Item("mi", "mi")))
        val list = column.getChildAt(0) as android.view.ViewGroup
        list.getChildAt(1).performClick()
        assertEquals(listOf(1), picked)
    }
}
