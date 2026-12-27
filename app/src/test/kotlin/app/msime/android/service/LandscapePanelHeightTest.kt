package app.msime.android.service

import android.view.View
import app.msime.android.keyboard.KeyAction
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

    private fun ServiceHarness.panelHeight() = (unified.view.parent as View).layoutParams.height

    private fun heightsWith(keyboardType: Int, width: Int = 866): Pair<Int, Int> {
        SettingsStore(RuntimeEnvironment.getApplication()).setKeyboardType(keyboardType)
        val harness = ServiceHarness()
        harness.layOut(width)
        val keyboard = harness.keyboardView.height
        harness.press(KeyAction.Symbols)
        return keyboard to harness.panelHeight()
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
        assertEquals(laidOut, harness.panelHeight())
    }

    @Test
    @Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-mdpi")
    fun theUprightPanelKeepsItsOwnHeight() {
        val (keyboard, panel) = heightsWith(SettingsStore.KEYBOARD_26, 411)
        assertTrue("$keyboard", keyboard in 1 until 300)
        assertEquals(300, panel)
    }
}
