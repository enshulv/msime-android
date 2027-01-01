/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Looper
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedText
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputConnectionWrapper
import android.view.inputmethod.SurroundingText
import android.widget.TextView
import app.msime.android.MSIMEInputService
import app.msime.android.R
import app.msime.android.core.MsimeEngine
import app.msime.android.core.MsimeInputService
import app.msime.android.editor.EditorModel
import app.msime.android.editor.Editors
import app.msime.android.editor.InputClient
import app.msime.android.editor.TextEditorModel
import app.msime.android.ime.CandidateLongPress
import app.msime.android.ime.ClipboardController
import app.msime.android.ime.EngineLoad
import app.msime.android.ime.HardwareController
import app.msime.android.ime.HardwareInput
import app.msime.android.ime.InputController
import app.msime.android.ime.InputPanelActions
import app.msime.android.ime.KeyDispatch
import app.msime.android.ime.KeyboardChrome
import app.msime.android.ime.KeyboardFeatures
import app.msime.android.ime.KeyboardScreen
import app.msime.android.ime.KeyboardWindow
import app.msime.android.ime.LanguageState
import app.msime.android.ime.PanelHost
import app.msime.android.ime.QuickModes
import app.msime.android.ime.ServiceHardwareSurface
import app.msime.android.ime.Surface
import app.msime.android.ime.UnifiedPanelController
import app.msime.android.keyboard.CandidateView
import app.msime.android.keyboard.ExpandedCandidateView
import app.msime.android.keyboard.KeyAction
import app.msime.android.keyboard.KeyPopup
import app.msime.android.keyboard.KeyboardLayouts
import app.msime.android.keyboard.KeyboardView
import app.msime.android.panels.KeyboardPanel
import app.msime.android.testing.EndOfTest
import java.util.concurrent.ConcurrentLinkedQueue
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowDialog

val application: Context get() = RuntimeEnvironment.getApplication()

fun settingsPreferences() = application.getSharedPreferences("msime_settings", Context.MODE_PRIVATE)

class RecordingWindow : KeyboardWindow {
    var requests = 0
        private set

    override var shown = false
        private set

    override fun requestShow() {
        requests++
        shown = true
    }
}

private object LoadFailures {
    private val uncaught = ConcurrentLinkedQueue<String>()

    init {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            uncaught.add("${thread.name}: ${error.stackTraceToString()}")
            previous?.uncaughtException(thread, error)
        }
    }

    fun watch() = Unit

    fun report(): String = (
        uncaught + Thread.getAllStackTraces()
            .filterKeys { it.name == "msime-init" || it == Thread.currentThread() }
            .map { (thread, stack) -> "${thread.name} ${thread.state}\n" + stack.joinToString("\n") { "  at $it" } }
        ).joinToString("\n")
}

class ServiceHarness(
    inputType: Int = InputType.TYPE_CLASS_TEXT,
    private val editor: EditorModel = Editors.unreadable(),
    private val loadMayFail: Boolean = false,
    private val awaitLoad: Boolean = true
) {
    constructor(editor: EditorModel) : this(editor.info.inputType, editor)

    val edits = mutableListOf<String>()

    val window = RecordingWindow()

    val screen: String get() = editor.text

    fun editorLetsGoOfComposing() {
        editor.connection.finishComposingText()
    }

    private val watching = LoadFailures.watch()

    val service: MsimeInputService = declaredInTheManifest()

    private val forget = EndOfTest.release { destroyIfRunning() }

    fun retire() {
        destroyIfRunning()
        forget()
    }

    private var connected = true

    var refusesCommits = false

    var swallowsCommits = false

    var ignoresDeletes = false

    var longestRead = Int.MAX_VALUE

    val traffic = mutableListOf<String>()

    private fun <T> read(call: String, answer: () -> T): T {
        traffic.add("read $call")
        return answer()
    }

    val reads = mutableListOf<String>()

    var hidesTextAfter = false

    fun stop() {
        editor.connection.finishComposingText()
        connected = false
        service.onDestroy()
    }

    private fun destroyIfRunning() {
        if (field("engine") != null) stop()
    }

    init {
        if (awaitLoad) awaitTheEngine()
        shadowOf(Looper.getMainLooper()).idle()
        hardwareSurface().window = window
        val told = editor.framework.immediate
        val info = if (told) EditorInfo().also { it.inputType = inputType } else editor.info
        set("mStartedInputConnection", logged(editor.connection))
        set("mInputEditorInfo", info)
        service.onCreateInputView()
        service.onStartInput(info, false)
        service.onStartInputView(info, false)
        set("mInputStarted", true)
        set("mInputViewStarted", true)
        edits.clear()
        if (!told) editor.attach(client())
    }

    private fun awaitTheEngine() {
        var waited = 0
        while (!load.ready) {
            check(waited++ < 600) { "engine did not load\n" + LoadFailures.report() }
            Thread.sleep(50)
            shadowOf(Looper.getMainLooper()).idle()
        }
        check(loadMayFail || load.problem == null) {
            "engine did not load: ${load.problem}\n${load.outcome.cause?.stackTraceToString()}"
        }
    }

    private fun declaredInTheManifest(): MsimeInputService {
        val application = RuntimeEnvironment.getApplication()
        val released = ComponentName(application, MSIMEInputService::class.java)
        val entry = ServiceInfo(application.packageManager.getServiceInfo(released, PackageManager.GET_META_DATA))
        entry.name = MsimeInputService::class.java.name
        shadowOf(application.packageManager).addOrUpdateService(entry)
        return Robolectric.buildService(MsimeInputService::class.java).create().get()
    }

    private fun client() = object : InputClient {
        override fun selectionChanged(
            oldStart: Int,
            oldEnd: Int,
            start: Int,
            end: Int,
            composingStart: Int,
            composingEnd: Int
        ) = service.onUpdateSelection(oldStart, oldEnd, start, end, composingStart, composingEnd)

        override fun restarted(info: EditorInfo) {
            service.onStartInput(info, true)
            service.onStartInputView(info, true)
        }

        override fun keyDown(code: Int, event: KeyEvent) = service.onKeyDown(code, event)

        override fun keyUp(code: Int, event: KeyEvent) = service.onKeyUp(code, event)
    }

    val engine: MsimeEngine get() = field("engine") as MsimeEngine

    val load: EngineLoad get() = field("load") as EngineLoad

    val keys: KeyDispatch get() = field("keys") as KeyDispatch

    private val ui: KeyboardScreen get() = field("screen") as KeyboardScreen

    fun refreshView() = ui.update()

    fun openSurface(surface: Surface) = ui.openSurface(surface)

    fun openMenuPanel() = ui.openMenu()

    fun panelActions(): KeyboardPanel.Actions = InputPanelActions({ input }, {}, {})

    val rootView: View get() = ui.root!!

    val menuPanel: View get() = ui.privately("menuPanel") as View

    val keyPopup: KeyPopup get() = ui.popup!!

    val expandedView: ExpandedCandidateView get() = ui.expanded!!

    val preeditChip: View get() = ui.root!!.findViewById(R.id.preedit_chip)

    val longPress: CandidateLongPress get() = keys.privately("longPress") as CandidateLongPress

    fun dropCandidateView() {
        dropped(ui, "candidates")
    }

    private fun Any.privately(name: String): Any? =
        javaClass.getDeclaredField(name).also { it.isAccessible = true }.get(this)

    private fun dropped(owner: Any, name: String) =
        owner.javaClass.getDeclaredField(name).also { it.isAccessible = true }.set(owner, null)

    val unified: UnifiedPanelController get() = field("unified") as UnifiedPanelController
    val clips: ClipboardController get() = field("clips") as ClipboardController
    fun openClipboardPanel() = ui.openClipboard()

    val input: InputController get() = field("input") as InputController

    val languageMode: Int get() = (field("languages") as LanguageState).mode

    val overlay: View get() = ui.popupOverlay!!

    fun candidateBarShown(): Boolean =
        generateSequence(ui.root!!.findViewById<View>(R.id.candidate_view)) { it.parent as? View }
            .all { it.visibility == View.VISIBLE }

    val keyboardView: KeyboardView get() = ui.keyboard!!

    val candidateStrip: CandidateView get() = ui.candidates!!

    private fun views(view: View): List<View> = listOf(view) +
        if (view is ViewGroup) (0 until view.childCount).flatMap { views(view.getChildAt(it)) } else emptyList()

    fun menu(): List<String> = views(overlay).filterIsInstance<TextView>().map { it.text.toString() }

    fun attach() {
        if (rootView.windowToken != null) return
        val host = Robolectric.buildActivity(Activity::class.java).setup().get()
        (rootView.parent as? ViewGroup)?.removeView(rootView)
        host.setContentView(rootView)
    }

    fun pickLanguage(name: String) {
        attach()
        press(KeyAction.Language, KeyboardLayouts.ACTION_LONG_PRESS)
        val row = views(ShadowDialog.getLatestDialog().window!!.decorView).filterIsInstance<TextView>()
            .first { it.text.toString() == name }
        generateSequence<View>(row) { it.parent as? View }.first { it.hasOnClickListeners() }.performClick()
    }

    val committed: List<String>
        get() = edits.filter { it.startsWith("commitText ") }.map { it.removePrefix("commitText ") }

    fun press(action: KeyAction, gesture: Int = KeyboardLayouts.ACTION_TAP) =
        keys.onKey(KeyboardLayouts.Key("", action), gesture)

    fun enterField(type: Int, options: Int = 0) {
        val info = EditorInfo().also {
            it.inputType = type
            it.imeOptions = options
        }
        set("mInputEditorInfo", info)
        service.onStartInput(info, false)
        service.onStartInputView(info, false)
    }

    fun type(text: String) = text.forEach { press(KeyAction.Letter(it)) }

    private fun hardwareSurface() = (field("hardwareSurface\$delegate") as Lazy<*>).value as ServiceHardwareSurface

    private fun logged(target: InputConnection): InputConnection = object : InputConnectionWrapper(target, false) {
        override fun getTextBeforeCursor(n: Int, flags: Int): CharSequence? {
            reads.add("before $n")
            return read("before") { super.getTextBeforeCursor(minOf(n, longestRead), flags) }
        }

        override fun getTextAfterCursor(n: Int, flags: Int): CharSequence? {
            reads.add("after $n")
            if (hidesTextAfter) return null
            return read("after") { super.getTextAfterCursor(n, flags) }
        }

        override fun getSelectedText(flags: Int): CharSequence? {
            reads.add("selected")
            return read("selected") { super.getSelectedText(flags) }
        }

        override fun getCursorCapsMode(reqModes: Int): Int = read("caps") { super.getCursorCapsMode(reqModes) }

        override fun getSurroundingText(beforeLength: Int, afterLength: Int, flags: Int): SurroundingText? {
            reads.add("surrounding $beforeLength $afterLength")
            return read("surrounding") { super.getSurroundingText(beforeLength, afterLength, flags) }
        }

        override fun getExtractedText(request: ExtractedTextRequest, flags: Int): ExtractedText? {
            reads.add("whole")
            return read("extracted") { super.getExtractedText(request, flags) }
        }

        override fun setComposingRegion(start: Int, end: Int): Boolean =
            !connected || super.setComposingRegion(start, end)

        override fun finishComposingText(): Boolean = !connected || super.finishComposingText()

        override fun commitText(text: CharSequence, newCursorPosition: Int): Boolean {
            edits.add("commitText $text")
            traffic.add("write commit")
            if (refusesCommits) return false
            if (swallowsCommits) return true
            return !connected || super.commitText(text, newCursorPosition)
        }

        override fun setComposingText(text: CharSequence, newCursorPosition: Int): Boolean {
            edits.add("setComposingText $text")
            return !connected || super.setComposingText(text, newCursorPosition)
        }

        override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
            edits.add("delete $beforeLength")
            traffic.add("write delete")
            return !connected || ignoresDeletes || super.deleteSurroundingText(beforeLength, afterLength)
        }

        override fun sendKeyEvent(event: KeyEvent): Boolean {
            if (event.action == KeyEvent.ACTION_DOWN) edits.add("key ${event.keyCode}")
            return !connected || super.sendKeyEvent(event)
        }
    }

    fun tapAt(cursor: Int) {
        val field = editor as TextEditorModel
        val old = field.selectionEnd
        field.tap(cursor)
        service.onUpdateSelection(old, old, cursor, cursor, field.composingStart, field.composingEnd)
    }

    fun selectText(from: Int, to: Int) {
        val field = editor as TextEditorModel
        val old = field.selectionEnd
        field.select(from, to)
        service.onUpdateSelection(old, old, from, to, field.composingStart, field.composingEnd)
    }

    fun reportCursor() {
        val field = editor as TextEditorModel
        val at = field.selectionEnd
        service.onUpdateSelection(-1, -1, at, at, field.composingStart, field.composingEnd)
    }

    private fun declared(name: String) = generateSequence<Class<*>>(service.javaClass) { it.superclass }
        .flatMap { it.declaredFields.asSequence() }
        .first { it.name == name }
        .also { it.isAccessible = true }

    private fun field(name: String): Any? = declared(name).get(service)

    private fun set(name: String, value: Any?) = declared(name).set(service, value)
}

private fun MsimeInputService.wired(name: String): Any? =
    MsimeInputService::class.java.getDeclaredField(name).also { it.isAccessible = true }.get(this)

val MsimeInputService.engineOrNull: MsimeEngine? get() = wired("engine") as MsimeEngine?

val MsimeInputService.featureRegistry: KeyboardFeatures get() = wired("features") as KeyboardFeatures

val MsimeInputService.panelHost: PanelHost get() = wired("panels") as PanelHost

val MsimeInputService.chrome: KeyboardChrome get() = wired("chrome") as KeyboardChrome

val MsimeInputService.hardwareInput: HardwareInput get() = wired("hardware") as HardwareInput

val MsimeInputService.hardwareController: HardwareController
    get() = hardwareInput.javaClass.getDeclaredField("controller").also { it.isAccessible = true }
        .get(hardwareInput) as HardwareController

val MsimeInputService.quickModes: QuickModes get() = wired("quickModes") as QuickModes
