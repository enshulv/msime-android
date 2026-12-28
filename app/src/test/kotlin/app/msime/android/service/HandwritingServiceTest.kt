package app.msime.android.service

import android.os.Looper
import android.view.ViewGroup
import app.msime.android.editor.Editors
import app.msime.android.handwriting.stroke
import app.msime.android.handwriting.syntheticModel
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
    private fun menuPanels() = ServiceHarness().service.panelHost.available.map { it.title }

    private fun switchOn() {
        settingsPreferences().edit().putBoolean(SettingKeys.AndroidHandwritingEnabled.STORAGE, true).commit()
    }

    private fun open(keyboard: ServiceHarness, panel: KeyboardPanel) {
        keyboard.openSurface(Surface.Custom(panel))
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
    fun handwritingIsInTheMenuUntilSwitchedOff() {
        assertEquals(true, "手写" in menuPanels())
        settingsPreferences().edit().putBoolean(SettingKeys.AndroidHandwritingEnabled.STORAGE, false).commit()
        assertEquals(false, "手写" in menuPanels())
    }

    @Test
    fun aPunctuationKeyPressedBeforeTheInkIsRecognisedTypesNothing() {
        switchOn()
        installModel()
        val field = Editors.direct("好的")
        val keyboard = ServiceHarness(editor = field)
        val panel = keyboard.service.panelHost.available.single { it.title == "手写" }
        open(keyboard, panel)
        val writing = (panel.view as ViewGroup).getChildAt(0) as HandwritingPanel
        writing.listener!!.onStroke(stroke(1 to 1, 9 to 9))

        writing.listener!!.onPunctuation(',')

        assertEquals("好的", field.text)
        awaitCandidates(panel, 2)
        assertEquals("好的", field.text)
        writing.listener!!.onKeyboard()
    }

    private fun writeTwelveLongCandidates(keyboard: ServiceHarness): KeyboardPanel {
        val words = "甲乙丙丁戊己庚辛壬癸子丑".mapIndexed { index, c -> "$c".repeat(5) to (20f - index) }
        val model = syntheticModel(*words.toTypedArray()).inputStream()
        assertEquals(InstallResult.INSTALLED, optionalResources(application).import(HANDWRITING_SIMPLIFIED, model))
        val panel = keyboard.service.panelHost.available.single { it.title == "手写" }
        open(keyboard, panel)
        val writing = (panel.view as ViewGroup).getChildAt(0) as HandwritingPanel
        writing.listener!!.onStroke(stroke(1 to 1, 9 to 9))
        awaitCandidates(panel, 12)
        return panel
    }

    @Test
    fun aCandidateOnTheSecondPageOfTheStripCanBePicked() {
        switchOn()
        val field = Editors.direct("")
        val keyboard = ServiceHarness(editor = field)
        val words = writeTwelveLongCandidates(keyboard).candidates()
        val strip = keyboard.candidateStrip

        strip.nextPage()
        assertEquals(1, strip.page)
        val first = strip.pages.start(1)!!
        keyboard.keys.onCandidateSelected(first)

        assertEquals(words[first], field.text)
    }

    @Test
    fun expandingShowsEveryHandwritingCandidateAndTheLastCanBePicked() {
        switchOn()
        val field = Editors.direct("")
        val keyboard = ServiceHarness(editor = field)
        val words = writeTwelveLongCandidates(keyboard).candidates()

        keyboard.keys.onExpand()
        assertEquals(words, keyboard.expandedView.visibleCandidates().map { it.text })
        keyboard.keys.onCandidateSelected(words.lastIndex)

        assertEquals(words.last(), field.text)
    }

    @Test
    fun backspaceInTheExpandedGridRemovesStrokesBeforeItTouchesTheText() {
        switchOn()
        installModel()
        val field = Editors.direct("好的")
        val keyboard = ServiceHarness(editor = field)
        val panel = keyboard.service.panelHost.available.single { it.title == "手写" }
        open(keyboard, panel)
        val writing = (panel.view as ViewGroup).getChildAt(0) as HandwritingPanel
        writing.listener!!.onStroke(stroke(1 to 1, 9 to 9))
        writing.listener!!.onStroke(stroke(2 to 2, 8 to 8))
        awaitCandidates(panel, 2)
        keyboard.keys.onExpand()

        keyboard.keys.onBackspace()
        keyboard.keys.onBackspace()
        assertEquals("好的", field.text)
        assertEquals(emptyList<String>(), panel.candidates())

        keyboard.keys.onBackspace()
        assertEquals("好", field.text)
    }
}
