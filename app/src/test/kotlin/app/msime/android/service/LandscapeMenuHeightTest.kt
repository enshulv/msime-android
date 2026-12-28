package app.msime.android.service

import android.view.View
import android.view.ViewGroup
import android.widget.TextView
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

    private fun ServiceHarness.menuHeight(): Int {
        openMenuPanel()
        return (menuPanel.parent as View).layoutParams.height
    }

    private fun ServiceHarness.expandedHeight(): Int {
        type("shi")
        openSurface(Surface.Expanded(null))
        return expandedView.layoutParams.height
    }

    @Test
    fun theMenuIsAsTallAsTheKeyboard() {
        val (harness, keyboard) = opened()
        assertEquals(keyboard, harness.menuHeight())
    }

    @Test
    fun theExpandedCandidatesTakeTheTopRowAndTheKeyboard() {
        val (harness, keyboard) = opened()
        assertEquals(TOP_ROW + keyboard, harness.expandedHeight())
    }

    @Test
    fun aKeyboardSetLowStillGivesTheMenuAndTheCandidatesRoomToTap() {
        SettingsStore(application).setInt("keyboard_height_percent", 30)
        val (harness, _) = opened()
        assertEquals(174, harness.menuHeight())
        assertEquals(TOP_ROW + 174, harness.expandedHeight())
    }

    @Test
    @Config(sdk = [34], qualifiers = UPRIGHT)
    fun theUprightMenuAndCandidatesAreAsTallAsTheKeyboard() {
        val (harness, keyboard) = opened(411)
        assertEquals(keyboard, harness.menuHeight())
        assertEquals(TOP_ROW + keyboard, harness.expandedHeight())
    }

    @Test
    @Config(sdk = [34], qualifiers = UPRIGHT)
    fun theUprightSymbolPanelOfTheNineKeysIsAsTallAsTheKeyboard() {
        SettingsStore(application).setInt("keyboard_type", SettingsStore.KEYBOARD_9)
        val (harness, keyboard) = opened(411)
        harness.press(KeyAction.Symbols)
        assertEquals(keyboard, (harness.menuPanel.parent as View).layoutParams.height)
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
        SettingsStore(application).setBool("android.handwriting_enabled", true)
        val (harness, keyboard) = opened(411)
        assertTrue("$keyboard", keyboard in 1 until 300)
        assertEquals(List(3) { keyboard }, harness.handwritingHeights(411))
    }
}
