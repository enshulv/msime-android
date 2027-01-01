package app.msime.android.keyboard

import android.content.Context
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h800dp-mdpi")
class SeparatorShiftSwipeTest {
    private val typed = mutableListOf<Pair<KeyAction, Int>>()

    private fun keyboard(direction: Int, spelling: KeySpelling): KeyboardView {
        RuntimeEnvironment.getApplication().getSharedPreferences("msime_settings", Context.MODE_PRIVATE)
            .edit().putInt("swipe_symbol_direction", direction).commit()
        return KeyboardView(RuntimeEnvironment.getApplication()).apply {
            setLayout(KeyboardLayout.QWERTY)
            setListener(object : KeyboardView.Listener {
                override fun onKey(key: KeyboardLayouts.Key, action: Int) {
                    typed.add(key.action to action)
                }

                override fun onHeightChanged() = Unit
            })
            setSpelling(spelling)
            measure(
                View.MeasureSpec.makeMeasureSpec(411, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
            )
            layout(0, 0, measuredWidth, measuredHeight)
        }
    }

    private fun KeyboardView.shiftCell(): RectF {
        fun field(name: String): Any? = KeyboardView::class.java.getDeclaredField(name)
            .also { it.isAccessible = true }
            .get(this)
        val rows = field("rows") as List<*>
        val rects = field("keyRects") as List<*>
        rows.forEachIndexed { r, row ->
            (row as List<*>).forEachIndexed { c, key ->
                if ((key as KeyboardLayouts.Key).action == KeyAction.Shift) return (rects[r] as List<*>)[c] as RectF
            }
        }
        error("no shift key")
    }

    private fun KeyboardView.touch(action: Int, dy: Float) {
        val cell = shiftCell()
        val event = MotionEvent.obtain(0, 0, action, cell.centerX(), cell.centerY() + dy, 0)
        onTouchEvent(event)
        event.recycle()
    }

    private fun KeyboardView.swipe(dy: Float) {
        touch(MotionEvent.ACTION_DOWN, 0f)
        touch(MotionEvent.ACTION_MOVE, dy)
        touch(MotionEvent.ACTION_UP, dy)
    }

    private val composingFullPinyin = KeySpelling(composing = true, chinese = true, separates = true)

    @Test
    fun tapStillSeparates() {
        val keyboard = keyboard(1, composingFullPinyin)
        keyboard.touch(MotionEvent.ACTION_DOWN, 0f)
        keyboard.touch(MotionEvent.ACTION_UP, 0f)
        assertEquals(listOf<Pair<KeyAction, Int>>(KeyAction.Separator to KeyboardLayouts.ACTION_TAP), typed)
    }

    @Test
    fun configuredDownSwipeTogglesShift() {
        val keyboard = keyboard(1, composingFullPinyin)
        keyboard.swipe(40f)
        assertEquals(
            listOf<Pair<KeyAction, Int>>(KeyAction.Shift to KeyboardLayouts.ACTION_SWIPE_DOWN),
            typed
        )
    }

    @Test
    fun configuredUpSwipeTogglesShift() {
        val keyboard = keyboard(2, composingFullPinyin)
        keyboard.swipe(-40f)
        assertEquals(
            listOf<Pair<KeyAction, Int>>(KeyAction.Shift to KeyboardLayouts.ACTION_SWIPE_UP),
            typed
        )
    }

    @Test
    fun oppositeDirectionStillSeparates() {
        val keyboard = keyboard(1, composingFullPinyin)
        keyboard.swipe(-40f)
        assertEquals(
            listOf<Pair<KeyAction, Int>>(KeyAction.Separator to KeyboardLayouts.ACTION_SWIPE_UP),
            typed
        )
    }

    @Test
    fun offDirectionDoesNotToggleShift() {
        val keyboard = keyboard(0, composingFullPinyin)
        keyboard.swipe(40f)
        assertEquals(
            listOf<Pair<KeyAction, Int>>(KeyAction.Separator to KeyboardLayouts.ACTION_SWIPE_DOWN),
            typed
        )
    }

    @Test
    fun swipeOutsideFullPinyinCompositionStaysShift() {
        val keyboard = keyboard(1, KeySpelling())
        keyboard.swipe(40f)
        assertEquals(
            listOf<Pair<KeyAction, Int>>(KeyAction.Shift to KeyboardLayouts.ACTION_SWIPE_DOWN),
            typed
        )
    }
}
