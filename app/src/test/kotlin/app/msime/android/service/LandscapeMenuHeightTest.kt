package app.msime.android.service

import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import app.msime.android.R
import app.msime.android.ime.Surface
import app.msime.android.keyboard.KeyAction
import app.msime.android.settings.SettingsStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

private const val TOP_ROW = 52
private const val LOWEST = 173
private const val UPRIGHT = "zh-rCN-w411dp-h891dp-mdpi"

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w866dp-h411dp-land-mdpi")
class LandscapeMenuHeightTest {
    private val application get() = RuntimeEnvironment.getApplication()

    private fun ServiceHarness.layOut(width: Int) {
        rootView.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        rootView.layout(0, 0, width, rootView.measuredHeight)
    }

    private fun opened(width: Int = 866): Pair<ServiceHarness, Int> {
        val harness = ServiceHarness()
        harness.layOut(width)
        return harness to harness.keyboardView.height
    }

    private fun ServiceHarness.windowHeight(): Int =
        rootView.findViewById<View>(R.id.one_handed_frame).measuredHeight + rootView.paddingBottom

    private fun ServiceHarness.menuHeight(): Int {
        openMenuPanel()
        return (menuPanel.parent as View).layoutParams.height
    }

    private fun ServiceHarness.windowWhileExpanded(width: Int = 866): Int {
        type("shi")
        openSurface(Surface.Expanded(null))
        layOut(width)
        assertTrue(expandedView.height > 0)
        return windowHeight()
    }

    @Test
    fun theMenuTakesTheTopRowAndTheKeyboard() {
        val (harness, _) = opened()
        val idle = harness.windowHeight()
        assertEquals(idle, harness.menuHeight())
    }

    @Test
    fun theExpandedCandidatesTakeTheTopRowAndTheKeyboard() {
        val (harness, _) = opened()
        val idle = harness.windowHeight()
        assertEquals(idle, harness.windowWhileExpanded())
    }

    @Test
    fun aKeyboardSetLowStillGivesTheMenuAndTheCandidatesRoomToTap() {
        SettingsStore(application).setInt("keyboard_height_percent", 30)
        val (harness, keyboard) = opened()
        val top = harness.windowHeight() - keyboard
        assertEquals(top + LOWEST, harness.menuHeight())
        assertEquals(top + LOWEST, harness.windowWhileExpanded())
    }

    @Test
    @Config(sdk = [34], qualifiers = UPRIGHT)
    fun theUprightMenuAndCandidatesTakeTheTopRowAndTheKeyboard() {
        val (harness, _) = opened(411)
        val idle = harness.windowHeight()
        assertEquals(idle, harness.menuHeight())
        assertEquals(idle, harness.windowWhileExpanded(411))
    }

    @Test
    @Config(sdk = [34], qualifiers = UPRIGHT)
    fun theUprightSymbolPanelOfTheNineKeysTakesTheTopRowAndTheKeyboard() {
        SettingsStore(application).setInt("keyboard_type", SettingsStore.KEYBOARD_9)
        val (harness, keyboard) = opened(411)
        harness.press(KeyAction.Symbols)
        assertEquals(TOP_ROW + keyboard, (harness.menuPanel.parent as View).layoutParams.height)
    }

    private fun texts(view: View): List<TextView> = when {
        view.visibility != View.VISIBLE -> emptyList()
        view is TextView -> listOf(view)
        view is ViewGroup -> (0 until view.childCount).flatMap { texts(view.getChildAt(it)) }
        else -> emptyList()
    }

    private fun ServiceHarness.handwritingHeights(width: Int): List<Int> {
        openMenuPanel()
        val card = texts(menuPanel).first { it.text.toString() == "手写" }.parent as View
        card.performClick()
        val area = menuPanel.parent as View
        return List(3) {
            refreshView()
            layOut(width)
            area.layoutParams.height
        }
    }

    @Test
    @Config(sdk = [34], qualifiers = UPRIGHT)
    fun uprightHandwritingKeepsTheKeyboardHeightOnEveryRefresh() {
        SettingsStore(application).setBool("handwriting_menu", true)
        val (harness, keyboard) = opened(411)
        assertTrue("$keyboard", keyboard in 1 until 300)
        assertEquals(List(3) { keyboard }, harness.handwritingHeights(411))
    }
}
