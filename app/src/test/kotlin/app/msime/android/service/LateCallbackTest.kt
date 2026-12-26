package app.msime.android.service

import android.content.res.Configuration
import android.inputmethodservice.InputMethodService
import android.text.InputType
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethod
import app.msime.android.keyboard.KeyAction
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LateCallbackTest {
    private fun field() = EditorInfo().also { it.inputType = InputType.TYPE_CLASS_TEXT }

    private val down = KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_A)

    private val up = KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_A)

    private val callbacks: List<Pair<String, ServiceHarness.() -> Unit>> = listOf(
        "start input" to { service.onStartInput(field(), false) },
        "restart input" to { service.onStartInput(field(), true) },
        "start input view" to { service.onStartInputView(field(), false) },
        "create input view" to { service.onCreateInputView() },
        "finish input view" to { service.onFinishInputView(false) },
        "finish input" to { service.onFinishInput() },
        "selection" to { service.onUpdateSelection(0, 0, 0, 0, -1, -1) },
        "selection with composing" to { service.onUpdateSelection(2, 2, 0, 0, 0, 2) },
        "key down" to { service.onKeyDown(KeyEvent.KEYCODE_A, down) },
        "back key" to
            { service.onKeyDown(KeyEvent.KEYCODE_BACK, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK)) },
        "key up" to { service.onKeyUp(KeyEvent.KEYCODE_A, up) },
        "letter" to { press(KeyAction.Letter('n')) },
        "language" to { press(KeyAction.Language) },
        "backspace" to { service.onBackspace() },
        "expand" to { service.onExpand() },
        "candidate" to { service.onCandidateSelected(0) },
        "candidate long press" to { service.onCandidateLongPress(0, "你", 0f, 0f) },
        "close" to { service.onClose() },
        "trim memory" to { service.onTrimMemory(80) },
        "configuration" to { service.onConfigurationChanged(Configuration(service.resources.configuration)) },
        "input view shown" to { service.onEvaluateInputViewShown() },
        "show requested" to { service.onShowInputRequested(InputMethod.SHOW_EXPLICIT, false) },
        "height" to { service.onHeightChanged() },
        "insets" to { service.onComputeInsets(InputMethodService.Insets()) }
    )

    @Test
    fun nothingTheSystemStillCallsAfterDestroyThrowsOrWrites() {
        val outcomes = callbacks.map { (name, call) ->
            val harness = ServiceHarness()
            harness.type("ni")
            harness.service.onDestroy()
            harness.edits.clear()
            val thrown = runCatching { harness.call() }.exceptionOrNull()?.javaClass?.simpleName
            "$name: ${thrown ?: "ok"} ${harness.edits.joinToString(",")}".trim()
        }

        assertEquals(callbacks.map { "${it.first}: ok" }.joinToString("\n"), outcomes.joinToString("\n"))
    }
}
