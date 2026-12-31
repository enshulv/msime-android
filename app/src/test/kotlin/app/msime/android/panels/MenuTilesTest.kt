package app.msime.android.panels

import android.content.Context
import android.view.ContextThemeWrapper
import android.view.View
import android.view.ViewGroup
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.ScrollView
import android.widget.TextView
import app.msime.android.R
import app.msime.android.core.MenuPanel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

private const val EVERY_ENTRY = 15

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w360dp-h740dp-mdpi")
class MenuTilesTest {
    private val context: Context
        get() = ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.Theme_Msime)

    private fun views(view: View): Sequence<View> = sequence {
        yield(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) yieldAll(views(view.getChildAt(i)))
    }

    private fun menu(width: Int, height: Int, chosen: (Int) -> Unit = {}): MenuPanel {
        val panel = MenuPanel(context)
        panel.setItems(
            List(EVERY_ENTRY) {
                MenuPanel.Item("完整名字$it", "说明$it", R.drawable.ic_settings, "短名$it") { chosen(it) }
            }
        )
        panel.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        panel.layout(0, 0, width, height)
        return panel
    }

    private fun MenuPanel.scroll() = views(this).filterIsInstance<ScrollView>().first()

    private fun MenuPanel.grid() = scroll().getChildAt(0) as GridLayout

    private fun assertEveryTileReachable(panel: MenuPanel) {
        val grid = panel.grid()
        val scroll = panel.scroll()
        assertEquals(EVERY_ENTRY, grid.childCount)
        scroll.scrollTo(0, grid.height)
        val last = grid.getChildAt(EVERY_ENTRY - 1)
        assertTrue("${last.bottom} ${scroll.scrollY} ${scroll.height}", last.bottom - scroll.scrollY <= scroll.height)
        for (i in 0 until grid.childCount) {
            val tile = grid.getChildAt(i)
            assertTrue("${tile.width}x${tile.height}", tile.width >= 44 && tile.height >= 56)
        }
    }

    @Test
    fun anUprightMenuIsFourColumnsOfIconsAndShortNamesAndScrollsToTheLast() {
        val panel = menu(360, 216 + 44)

        assertEquals(4, panel.grid().columnCount)
        assertEveryTileReachable(panel)
        val tile = panel.grid().getChildAt(0)
        assertEquals(1, views(tile).filterIsInstance<ImageView>().count())
        assertEquals(listOf("短名0"), views(tile).filterIsInstance<TextView>().map { it.text.toString() }.toList())
    }

    @Test
    @Config(sdk = [34], qualifiers = "zh-rCN-w866dp-h411dp-land-mdpi")
    fun aSidewaysMenuNeedsOnlyTwoRowsAtTheLowestHeight() {
        val panel = menu(866, 174)
        val grid = panel.grid()
        val first = grid.getChildAt(0)
        val rows = (EVERY_ENTRY + grid.columnCount - 1) / grid.columnCount

        assertEquals(2, rows)
        assertEquals(first.top, grid.getChildAt(grid.columnCount - 1).top)
        assertTrue("${first.minimumHeight}", first.minimumHeight >= 43 && first.width >= 44)
        assertTrue("${panel.scroll().height}", rows * (first.minimumHeight + 4) + 4 <= panel.scroll().height)
    }

    @Test
    fun aScreenReaderStillHearsTheNameAndWhatItDoes() {
        val tile = menu(360, 260).grid().getChildAt(3)

        assertEquals("完整名字3，说明3", tile.contentDescription.toString())
        assertTrue(tile.isClickable && tile.isFocusable)
    }

    @Test
    fun aTileDoesWhatItNames() {
        val chosen = mutableListOf<Int>()

        menu(360, 260, chosen::add).grid().getChildAt(7).performClick()

        assertEquals(listOf(7), chosen)
    }
}
