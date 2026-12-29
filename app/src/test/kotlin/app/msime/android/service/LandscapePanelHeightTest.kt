package app.msime.android.service

import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import app.msime.android.R
import app.msime.android.keyboard.KeyAction
import app.msime.android.keyboard.TopArea
import app.msime.android.settings.SettingsStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w866dp-h411dp-land-mdpi")
class LandscapePanelHeightTest {
    private fun ServiceHarness.layOut(width: Int) {
        rootView.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        rootView.layout(0, 0, width, rootView.measuredHeight)
    }

    private fun ServiceHarness.keyAreaHeight() = (unified.view.parent as View).layoutParams.height -
        rootView.findViewById<TopArea>(R.id.top_area).fullHeight

    private fun heightsWith(keyboardType: Int, width: Int = 866): Pair<Int, Int> {
        SettingsStore(RuntimeEnvironment.getApplication()).setKeyboardType(keyboardType)
        val harness = ServiceHarness()
        harness.layOut(width)
        val keyboard = harness.keyboardView.height
        harness.press(KeyAction.Symbols)
        return keyboard to harness.keyAreaHeight()
    }

    @Test
    fun thePanelIsAsTallAsTheFourRowKeyboard() {
        val (keyboard, panel) = heightsWith(SettingsStore.KEYBOARD_26)
        assertTrue("$keyboard", keyboard in 1 until 300)
        assertEquals(keyboard, panel)
    }

    @Test
    fun thePanelIsAsTallAsTheNineKeyKeyboard() {
        val (keyboard, panel) = heightsWith(SettingsStore.KEYBOARD_9)
        assertTrue("$keyboard", keyboard in 1 until 300)
        assertEquals(keyboard, panel)
    }

    @Test
    fun aPanelOpenedBeforeTheKeyboardWasLaidOutStillTakesItsHeight() {
        val laidOut = heightsWith(SettingsStore.KEYBOARD_26).first
        val harness = ServiceHarness()
        harness.press(KeyAction.Symbols)
        assertEquals(laidOut, harness.keyAreaHeight())
    }

    @Test
    fun aKeyboardSetLowIsNotMadeTallerByThePanel() {
        SettingsStore(RuntimeEnvironment.getApplication()).setInt("keyboard_height_percent", 30)
        val (keyboard, panel) = heightsWith(SettingsStore.KEYBOARD_26)
        assertTrue("$keyboard", keyboard < 174)
        assertEquals(keyboard, panel)
    }

    @Test
    @Config(sdk = [34], qualifiers = "zh-rCN-w640dp-h300dp-land-mdpi")
    fun aShortScreenGetsNoTallerPanelEither() {
        SettingsStore(RuntimeEnvironment.getApplication()).setInt("keyboard_height_percent", 30)
        val (keyboard, panel) = heightsWith(SettingsStore.KEYBOARD_26, 640)
        assertEquals(keyboard, panel)
    }

    private fun texts(view: View): List<TextView> = when {
        view.visibility != View.VISIBLE -> emptyList()
        view is TextView -> listOf(view)
        view is ViewGroup -> (0 until view.childCount).flatMap { texts(view.getChildAt(it)) }
        else -> emptyList()
    }

    private fun ServiceHarness.panelKey(label: String) =
        texts(unified.view).first { it.text.toString() == label }.performClick()

    @Test
    fun theKeysInTheSideColumnDeleteAndGoBack() {
        val harness = ServiceHarness()
        harness.press(KeyAction.Symbols)
        harness.unified.onToggleLock()
        harness.unified.onItemTap(0, "。")
        harness.edits.clear()
        harness.panelKey("删除")
        assertTrue("${harness.edits}", harness.edits.any { it == "delete 1" || it == "key 67" })
        harness.panelKey("ABC")
        assertEquals(View.GONE, (harness.unified.view.parent as View).visibility)
        assertEquals(View.VISIBLE, harness.keyboardView.visibility)
    }

    @Test
    @Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-mdpi")
    fun theUprightPanelIsAsTallAsTheKeyboardToo() {
        val (keyboard, panel) = heightsWith(SettingsStore.KEYBOARD_26, 411)
        assertTrue("$keyboard", keyboard in 1 until 300)
        assertEquals(keyboard, panel)
    }
}
