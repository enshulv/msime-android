package app.msime.android.ime

import android.app.Activity
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.TextView
import app.msime.android.handwriting.FakeRecognizer
import app.msime.android.handwriting.RecognizerStatus
import app.msime.android.handwriting.stroke
import app.msime.android.panels.HandwritingPanel
import app.msime.android.panels.KeyboardPanel
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import java.util.concurrent.Executor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowInputMethodManager

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN")
class HandwritingFeatureTest {
    private val context = RuntimeEnvironment.getApplication()
    private val connection = BaseInputConnection(View(context), true)
    private val gateway = EditorGateway({ connection }, { EditorInfo() })
    private val settings = SettingsStore(context)
    private val recognizer = FakeRecognizer()
    private var preedit: String? = null
    private var refreshes = 0
    private var closes = 0
    private var modelChanged: (() -> Unit)? = null
    private var watching = 0

    private val actions = object : KeyboardPanel.Actions {
        override fun refresh() {
            refreshes++
        }

        override fun commit(text: String) = throw AssertionError("would commit the composition as well")

        override fun close() {
            closes++
        }

        override fun delete() = throw AssertionError("the panel does not delete through the service")

        override fun space() = throw AssertionError("the panel does not type spaces through the service")

        override fun enter() = throw AssertionError("the panel does not send enter through the service")

        override fun paste(text: String) = throw AssertionError("the panel does not paste")
    }

    private val feature = HandwritingFeature(
        context,
        gateway,
        settings,
        { preedit },
        { it.toString() },
        { it.replace("软", "軟") },
        recognizer,
        Executor { it.run() },
        { changed ->
            modelChanged = changed
            watching++
            AutoCloseable { watching-- }
        }
    )

    private fun panel() = (feature.view as ViewGroup).getChildAt(0) as HandwritingPanel

    private fun open() {
        feature.opened(actions)
        (feature.view.parent as ViewGroup?)?.removeView(feature.view)
        Robolectric.buildActivity(Activity::class.java).setup().get().setContentView(feature.view)
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun write() {
        panel().listener!!.onStroke(stroke(1 to 1, 9 to 9))
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun press(code: Int) = feature.key(KeyEvent(KeyEvent.ACTION_DOWN, code))

    private fun views(view: View): List<View> {
        val group = view as? ViewGroup ?: return listOf(view)
        return listOf(view) + (0 until group.childCount).flatMap { views(group.getChildAt(it)) }
    }

    private fun labels() = views(feature.view).filterIsInstance<TextView>().map { it.text.toString() }

    @Test
    fun theMenuItemFollowsTheSwitch() {
        assertTrue(feature.available())
        settings.setBool(SettingKeys.AndroidHandwritingEnabled.STORAGE, false)
        assertFalse(feature.available())
        settings.setBool(SettingKeys.AndroidHandwritingEnabled.STORAGE, true)
        assertTrue(feature.available())
    }

    @Test
    fun writingListsCandidatesAndPickingOneKeepsTheComposition() {
        preedit = "ni"
        gateway.compose("ni")
        open()
        write()
        assertEquals(listOf("中", "国"), feature.candidates())
        assertTrue(refreshes > 0)
        feature.picked(1)
        assertEquals("国ni", connection.editable.toString())
        assertTrue(feature.candidates().isEmpty())
    }

    @Test
    fun closingForgetsTheInkAndReleasesTheModelWithoutCallingBack() {
        open()
        write()
        val before = refreshes
        feature.closed()
        assertEquals(before, refreshes)
        assertEquals(1, recognizer.released)
        assertTrue(feature.candidates().isEmpty())
        open()
        assertTrue(feature.candidates().isEmpty())
    }

    @Test
    fun candidatesGoThroughTheSessionConverter() {
        recognizer.answer = { app.msime.android.handwriting.Recognition.Candidates(listOf("软")) }
        open()
        write()
        assertEquals(listOf("軟"), feature.candidates())
    }

    @Test
    fun externalKeysChooseCloseOrPassThrough() {
        open()
        write()
        assertTrue(press(KeyEvent.KEYCODE_2))
        assertEquals("国", connection.editable.toString())
        assertTrue(press(KeyEvent.KEYCODE_ESCAPE))
        assertEquals(1, closes)
        assertFalse(press(KeyEvent.KEYCODE_A))
        assertEquals(2, closes)
        assertFalse(press(KeyEvent.KEYCODE_BACK))
        assertFalse(press(KeyEvent.KEYCODE_SHIFT_LEFT))
        assertEquals(2, closes)
    }

    @Test
    fun theKeyboardKeyClosesThePanel() {
        open()
        panel().listener!!.onKeyboard()
        assertEquals(1, closes)
    }

    private fun press(label: String) =
        views(feature.view).filterIsInstance<TextView>().first { it.text == label }.performClick()

    @Test
    fun aMissingModelSendsDownloadAndImportToTheResourcePage() {
        recognizer.current = RecognizerStatus.ModelMissing
        open()
        for (label in listOf("下载", "导入")) {
            press(label)
            val started = shadowOf(context).nextStartedActivity
            assertEquals("app.msime.android.home.OptionalResourcesActivity", started.component!!.className)
            assertNull(shadowOf(context).nextStartedActivity)
        }
    }

    @Test
    fun aModelInstalledWhileThePanelIsOpenClearsTheNotice() {
        recognizer.current = RecognizerStatus.ModelMissing
        open()
        recognizer.current = RecognizerStatus.Ready
        modelChanged!!()
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse("导入" in labels())
        feature.closed()
        assertEquals(0, watching)
    }

    @Test
    @Config(shadows = [CountingInputMethodPicker::class])
    fun switchingInputMethodFromAnUnusableRecognizerOpensTheSystemPicker() {
        CountingInputMethodPicker.shown = 0
        recognizer.current = RecognizerStatus.Unavailable
        open()

        press("切换输入法")

        assertEquals(1, CountingInputMethodPicker.shown)
    }

    @Test
    @Config(shadows = [CountingInputMethodPicker::class])
    fun aMissingOrBrokenModelAlsoOffersAnotherInputMethod() {
        CountingInputMethodPicker.shown = 0
        for (status in listOf(RecognizerStatus.ModelMissing, RecognizerStatus.ModelBroken)) {
            recognizer.current = status
            open()

            press("切换输入法")

            feature.closed()
        }
        assertEquals(2, CountingInputMethodPicker.shown)
    }
}

@Implements(InputMethodManager::class)
class CountingInputMethodPicker : ShadowInputMethodManager() {
    @Implementation
    fun showInputMethodPicker() {
        shown++
    }

    companion object {
        var shown = 0
    }
}
