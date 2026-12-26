package app.msime.android.service

import android.os.Looper
import android.view.ViewGroup
import app.msime.android.editor.Editors
import app.msime.android.handwriting.stroke
import app.msime.android.handwriting.syntheticModel
import app.msime.android.ime.PanelHost
import app.msime.android.ime.Surface
import app.msime.android.panels.HandwritingPanel
import app.msime.android.panels.KeyboardPanel
import app.msime.android.resources.HANDWRITING_SIMPLIFIED
import app.msime.android.resources.InstallResult
import app.msime.android.resources.optionalResources
import app.msime.android.settings.SettingKeys
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN")
class HandwritingServiceTest {
    private fun panels(keyboard: ServiceHarness): PanelHost {
        val field = keyboard.service.javaClass.getDeclaredField("panels").also { it.isAccessible = true }
        return field.get(keyboard.service) as PanelHost
    }

    private fun menuPanels() = panels(ServiceHarness()).available.map { it.title }

    private fun switchOn() {
        settingsPreferences().edit().putBoolean(SettingKeys.AndroidHandwritingEnabled.STORAGE, true).commit()
    }

    private fun open(keyboard: ServiceHarness, panel: KeyboardPanel) {
        val method = keyboard.service.javaClass.getDeclaredMethod("openSurface", Surface::class.java)
        method.isAccessible = true
        method.invoke(keyboard.service, Surface.Custom(panel))
    }

    private fun installModel() {
        val model = syntheticModel("一" to 2f, "二" to 1f).inputStream()
        assertEquals(InstallResult.INSTALLED, optionalResources(application).import(HANDWRITING_SIMPLIFIED, model))
    }

    private fun awaitCandidates(panel: KeyboardPanel, count: Int) {
        var waited = 0
        do {
            check(waited++ < 200) { "no candidates" }
            Thread.sleep(20)
            shadowOf(Looper.getMainLooper()).idle()
        } while (panel.candidates().size != count)
    }

    @Test
    fun theServiceOffersHandwritingOnlyWhileSwitchedOn() {
        assertEquals(false, "手写" in menuPanels())
        switchOn()
        assertEquals(true, "手写" in menuPanels())
    }

    @Test
    fun aPunctuationKeyPressedBeforeTheInkIsRecognisedTypesNothing() {
        switchOn()
        installModel()
        val field = Editors.direct("好的")
        val keyboard = ServiceHarness(editor = field)
        val panel = panels(keyboard).available.single { it.title == "手写" }
        open(keyboard, panel)
        val writing = (panel.view as ViewGroup).getChildAt(0) as HandwritingPanel
        writing.listener!!.onStroke(stroke(1 to 1, 9 to 9))

        writing.listener!!.onPunctuation(',')

        assertEquals("好的", field.text)
        awaitCandidates(panel, 2)
        assertEquals("好的", field.text)
        writing.listener!!.onKeyboard()
    }

    @Test
    fun backspaceInTheExpandedGridRemovesStrokesBeforeItTouchesTheText() {
        switchOn()
        installModel()
        val field = Editors.direct("好的")
        val keyboard = ServiceHarness(editor = field)
        val panel = panels(keyboard).available.single { it.title == "手写" }
        open(keyboard, panel)
        val writing = (panel.view as ViewGroup).getChildAt(0) as HandwritingPanel
        writing.listener!!.onStroke(stroke(1 to 1, 9 to 9))
        writing.listener!!.onStroke(stroke(2 to 2, 8 to 8))
        awaitCandidates(panel, 2)
        keyboard.service.onExpand()

        keyboard.service.onBackspace()
        keyboard.service.onBackspace()
        assertEquals("好的", field.text)
        assertEquals(emptyList<String>(), panel.candidates())

        keyboard.service.onBackspace()
        assertEquals("好", field.text)
    }
}
