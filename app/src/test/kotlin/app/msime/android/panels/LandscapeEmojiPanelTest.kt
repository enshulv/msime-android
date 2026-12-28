package app.msime.android.panels

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.os.SystemClock
import android.view.ContextThemeWrapper
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import app.msime.android.R
import app.msime.android.core.PanelView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

private const val WIDTH = 866
private const val FOUR_ROWS = 174
private const val FIVE_ROWS = 226
private const val SIDE = 56
private const val ACTIONS = 64
private const val ONE_HANDED = 360
private val ACTION_LABELS = listOf("ABC", "删除")
private val TAB_LABELS = listOf("最近使用", "表情", "颜文字", "符号")

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w866dp-h411dp-land-mdpi")
class LandscapeEmojiPanelTest {
    private val context: Context
        get() = ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.Theme_Msime)

    private val tapped = ArrayList<Int>()

    private val listener = object : PanelView.Listener {
        override fun onItemTap(index: Int, text: String) {
            tapped.add(index)
        }

        override fun onItemLongPress(index: Int, text: String) = Unit

        override fun onClose() = Unit

        override fun onTabSelected(index: Int) = Unit

        override fun onBackspace() = Unit

        override fun onBackToKeyboard() = Unit
    }

    private fun panel(
        tab: PanelTab = PanelTab.EMOJI,
        categories: List<String> = listOf("表情", "人物", "动物", "食物", "旅行"),
        width: Int = WIDTH,
        height: Int = FOUR_ROWS
    ) = UnifiedPanelView(context) {}.also {
        it.picker.setListener(listener)
        it.select(tab)
        it.showGrid(categories, 0, List(200) { index -> "e$index" })
        it.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        it.layout(0, 0, width, height)
    }

    private fun shown(view: View): Sequence<View> = sequence {
        if (view.visibility != View.VISIBLE) return@sequence
        yield(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) yieldAll(shown(view.getChildAt(i)))
    }

    private fun labels(root: View, text: String) =
        shown(root).filterIsInstance<TextView>().filter { it.text.toString() == text }.toList()

    private fun bounds(root: ViewGroup, view: View): Rect {
        val rect = Rect(0, 0, view.width, view.height)
        root.offsetDescendantRectToMyCoords(view, rect)
        return rect
    }

    private fun category(root: UnifiedPanelView, text: String) =
        labels(root, text).map { bounds(root, it) }.first { it.left < SIDE }

    private fun grid(root: UnifiedPanelView): View = shown(root.picker).first { it !is ViewGroup && it !is TextView }

    private fun tap(view: View, x: Float, y: Float) {
        view.draw(Canvas(Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)))
        val now = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(now, now, action, x, y, 0)
            view.dispatchTouchEvent(event)
            event.recycle()
        }
    }

    @Test
    fun theCategoriesStandInAColumnOnTheLeft() {
        val root = panel()
        val places = listOf("人物", "动物", "食物").map { category(root, it) }
        for (place in places) {
            assertEquals("$place", 0, place.left)
            assertEquals("$place", SIDE, place.width())
            assertTrue("$place", place.height() >= 44)
        }
        assertTrue("$places", places.zipWithNext().all { (above, below) -> below.top >= above.bottom })
    }

    @Test
    fun theTwoActionKeysShareAColumnOnTheRight() {
        for (height in listOf(FOUR_ROWS, FIVE_ROWS)) {
            val root = panel(height = height)
            val places = ACTION_LABELS.map { labels(root, it).single().let { key -> bounds(root, key) } }
            for (place in places) {
                assertTrue("$place", place.left >= WIDTH - ACTIONS && place.right <= WIDTH)
                assertTrue("$place", place.width() >= 44)
                assertTrue("$place", place.height() in height / 2..height / 2 + 1)
            }
            assertEquals(0, places.first().top)
            assertEquals(height, places.last().bottom)
        }
    }

    @Test
    fun theTabsFillTheRowBetweenTheColumnsAndTheGridTakesTheRest() {
        val root = panel()
        val tabs = TAB_LABELS.map { text ->
            labels(root, text).map { bounds(root, it) }.first { it.left >= SIDE }
        }
        for (tab in tabs) {
            assertEquals("$tab", 0, tab.top)
            assertEquals("$tab", 40, tab.height())
        }
        assertEquals(SIDE, tabs.first().left)
        assertEquals(WIDTH - ACTIONS, tabs.last().right)
        val grid = bounds(root, grid(root))
        assertEquals(Rect(SIDE, 40, WIDTH - ACTIONS, FOUR_ROWS), grid)
    }

    @Test
    fun aTabWithoutCategoriesTakesTheirColumn() {
        val root = panel(PanelTab.KAOMOJI, categories = emptyList())
        assertEquals(0, labels(root, "最近使用").single().let { bounds(root, it).left })
        assertEquals(0, bounds(root, grid(root)).left)
    }

    @Test
    fun anEmojiCellIsFortyTwoWideOrMoreAndThreeRowsFitUnderTheTabs() {
        val root = panel()
        val grid = grid(root)
        val columns = grid.width / 42
        val cell = grid.width.toFloat() / columns
        tap(grid, grid.width - cell / 2, 20f)
        tap(grid, cell / 2, grid.height - 8f)
        assertEquals(listOf(columns - 1, columns * 2), tapped)
    }

    @Test
    fun theThreeRowsShareTheHeightEvenly() {
        val grid = grid(panel())
        val columns = grid.width / 42
        tap(grid, grid.width.toFloat() / columns / 2, grid.height * 2 / 3f + 1.5f)
        assertEquals(listOf(columns * 2), tapped)
    }

    @Test
    fun aLongKaomojiShrinksThenElidesSoItStaysInItsRow() {
        val long = "(ﾉಥ益ಥ)ﾉ".repeat(90)
        val root = panel(PanelTab.KAOMOJI, categories = emptyList(), width = ONE_HANDED)
        root.picker.setContent("", listOf(long), null)
        val grid = grid(root)
        val canvas = Canvas(Bitmap.createBitmap(grid.width, grid.height, Bitmap.Config.ARGB_8888))
        grid.draw(canvas)
        val drawn = shadowOf(canvas).getDrawnTextEvent(0)
        assertTrue(drawn.text, "…" in drawn.text)
        assertTrue("${drawn.paint.textSize}", drawn.paint.textSize in 9f..14.99f)
        assertTrue(drawn.text, drawn.paint.measureText(drawn.text) <= grid.width)
    }

    @Test
    fun aShortKaomojiIsDrawnAsItIs() {
        val root = panel(PanelTab.KAOMOJI, categories = emptyList(), width = ONE_HANDED)
        root.picker.setContent("", listOf("^_^"), null)
        val grid = grid(root)
        val canvas = Canvas(Bitmap.createBitmap(grid.width, grid.height, Bitmap.Config.ARGB_8888))
        grid.draw(canvas)
        assertEquals("^_^", shadowOf(canvas).getDrawnTextEvent(0).text)
    }

    @Test
    fun aLongCategoryNameShrinksInsideItsColumn() {
        val root = panel(PanelTab.SYMBOL, categories = listOf("日语标点", "标点"))
        val name = labels(root, "日语标点").single()
        assertEquals(1, name.maxLines)
        assertEquals(TextView.AUTO_SIZE_TEXT_TYPE_UNIFORM, name.autoSizeTextType)
        assertEquals(44, name.height)
        assertEquals(SIDE, name.width)
    }

    @Test
    fun aTallerKeyboardShowsAFourthRow() {
        val root = panel(height = FIVE_ROWS)
        val grid = grid(root)
        val columns = grid.width / 42
        tap(grid, grid.width.toFloat() / columns / 2, grid.height - 8f)
        assertEquals(listOf(columns * 3), tapped)
    }

    @Test
    fun everyTabAndKeyStaysTappableOnAOneHandedKeyboard() {
        for (scale in listOf(1f, 1.3f)) {
            RuntimeEnvironment.setFontScale(scale)
            val root = panel(width = ONE_HANDED)
            val tabs = TAB_LABELS.map { text ->
                labels(root, text).map { it to bounds(root, it) }.first { it.second.left >= SIDE }
            }
            for ((label, place) in tabs) {
                assertTrue("${label.text} $place", place.width() >= 44 && place.height() >= 40)
                assertEquals("${label.text}", 1, label.maxLines)
                assertEquals("${label.text}", TextView.AUTO_SIZE_TEXT_TYPE_UNIFORM, label.autoSizeTextType)
            }
            assertTrue("$tabs", tabs.first().second.width() > tabs[1].second.width())
            assertEquals(ONE_HANDED - ACTIONS, tabs.last().second.right)
            for (text in ACTION_LABELS) {
                val place = bounds(root, labels(root, text).single())
                assertTrue("$text $place", place.width() >= 44 && place.right <= ONE_HANDED)
            }
        }
    }

    @Test
    fun aNarrowKeyboardKeepsCellsFortyTwoWideOrMore() {
        val grid = grid(panel(width = ONE_HANDED))
        tap(grid, grid.width - 1f, 20f)
        assertEquals(listOf(grid.width / 42 - 1), tapped)
    }

    @Test
    @Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-mdpi")
    fun anUprightGridShowsOnlyWholeRows() {
        val grid = grid(panel(width = 411, height = 40 + 40 + 180 + 50))
        val canvas = Canvas(Bitmap.createBitmap(grid.width, grid.height, Bitmap.Config.ARGB_8888))
        grid.draw(canvas)
        assertEquals(8 * 4, shadowOf(canvas).textHistoryCount)
    }

    @Test
    @Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-mdpi")
    fun theUprightPanelKeepsItsRowOfActionKeysUnderTheGrid() {
        val root = panel(width = 411, height = 300)
        val keys = ACTION_LABELS.map { labels(root, it).single().let { key -> bounds(root, key) } }
        assertEquals(1, keys.map { it.top }.distinct().size)
        assertEquals(Rect(0, 80, 411, 250), bounds(root, grid(root)))
    }
}
