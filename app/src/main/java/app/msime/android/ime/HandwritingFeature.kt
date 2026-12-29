package app.msime.android.ime

import android.content.Context
import android.content.Intent
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import app.msime.android.R
import app.msime.android.core.MsimeEngine
import app.msime.android.engine.Departure
import app.msime.android.engine.convertText
import app.msime.android.engine.leave
import app.msime.android.engine.pickedText
import app.msime.android.handwriting.CellRecognizer
import app.msime.android.handwriting.ESCAPE
import app.msime.android.handwriting.HandwritingKey
import app.msime.android.handwriting.HandwritingPreferences
import app.msime.android.handwriting.HandwritingRecognizer
import app.msime.android.handwriting.HandwritingSession
import app.msime.android.handwriting.NoticeAction
import app.msime.android.handwriting.Stroke
import app.msime.android.handwriting.ZinniaRecognizer
import app.msime.android.handwriting.handwritingKey
import app.msime.android.home.OptionalResourcesActivity
import app.msime.android.panels.HandwritingPanel
import app.msime.android.panels.KeyboardPanel
import app.msime.android.resources.HANDWRITING_ENGLISH
import app.msime.android.resources.HANDWRITING_SIMPLIFIED
import app.msime.android.resources.optionalResources
import app.msime.android.settings.SettingsStore
import java.util.concurrent.Executor
import java.util.concurrent.Executors

fun handwritingFeature(
    context: Context,
    editor: EditorGateway,
    settings: SettingsStore,
    engine: () -> MsimeEngine
): KeyboardPanel {
    val resources = optionalResources(context)
    return HandwritingFeature(
        context,
        editor,
        settings,
        { engine().takeIf { it.composing() }?.preedit() },
        { engine().punctuation(it) },
        { engine().convertText(it) },
        CellRecognizer(ZinniaRecognizer(resources)),
        Executors.newSingleThreadExecutor { Thread(it, "msime-handwriting").apply { isDaemon = true } },
        { changed ->
            val watched = listOf(HANDWRITING_SIMPLIFIED, HANDWRITING_ENGLISH).map { resources.observe(it, changed) }
            AutoCloseable { watched.forEach { it.close() } }
        },
        finishPicked = {
            val current = engine()
            if (current.pickedText().isEmpty()) "" else current.leave(Departure.TEXT_INSERTED).text
        }
    )
}

class HandwritingFeature(
    private val context: Context,
    editor: EditorGateway,
    private val settings: SettingsStore,
    preedit: () -> String?,
    punctuation: (Char) -> String,
    private val display: (String) -> String,
    private val recognizer: HandwritingRecognizer,
    private val worker: Executor,
    private val watchModel: (() -> Unit) -> AutoCloseable,
    finishPicked: () -> String = { "" }
) : KeyboardPanel {
    private val preferences = HandwritingPreferences(settings)
    private val host = HandwritingEditor(editor, preedit, punctuation, finishPicked)
    private val holder = FrameLayout(context)
    private var actions: KeyboardPanel.Actions? = null
    private var session: HandwritingSession? = null
    private var board: HandwritingPanel? = null
    private var watch: AutoCloseable? = null

    override val title: String get() = context.getString(R.string.handwriting_title)
    override val description: String get() = context.getString(R.string.handwriting_description)
    override val icon: Int get() = R.drawable.ic_tool_handwriting
    override val view: View get() = holder

    override fun available(): Boolean = preferences.enabled

    override fun opened(actions: KeyboardPanel.Actions) {
        this.actions = actions
        val panel = HandwritingPanel(context, preferences.strokeWidthDp)
        val opened = HandwritingSession(
            recognizer,
            host,
            preferences.language,
            worker,
            context.mainExecutor,
            display
        )
        session = opened
        watch = watchModel(opened::refresh)
        opened.listener = { state ->
            panel.render(state)
            actions.refresh()
        }
        panel.listener = listener(opened)
        panel.showMarks(host::mark)
        board = panel
        panel.render(opened.state)
        holder.removeAllViews()
        holder.addView(panel, FrameLayout.LayoutParams(MATCH, MATCH))
    }

    override fun marksChanged() {
        board?.showMarks(host::mark)
    }

    override fun closed() {
        board = null
        watch?.close()
        watch = null
        session?.listener = null
        session?.close()
        session = null
        actions = null
        holder.removeAllViews()
    }

    override fun candidates(): List<String> = session?.state?.candidates.orEmpty()

    override fun picked(index: Int) {
        session?.select(index)
    }

    override fun key(event: KeyEvent): Boolean {
        val open = session ?: return false
        val code = event.keyCode
        if (code == KeyEvent.KEYCODE_BACK || KeyEvent.isModifierKey(code)) return false
        val typed = if (code == KeyEvent.KEYCODE_ESCAPE) ESCAPE else event.unicodeChar.toChar()
        return when (val key = handwritingKey(typed, open.state.candidates.size)) {
            is HandwritingKey.Choose -> {
                open.choose(key.index)
                true
            }

            HandwritingKey.Close -> {
                actions?.close()
                true
            }

            HandwritingKey.CloseAndType -> {
                actions?.close()
                false
            }
        }
    }

    override fun backspace(): Boolean {
        val open = session ?: return false
        if (open.state.strokes.isEmpty()) return false
        open.backspace()
        return true
    }

    private fun listener(open: HandwritingSession) = object : HandwritingPanel.Listener {
        override fun onCanvasSize(width: Float, height: Float) = open.resize(width, height)

        override fun onStroke(stroke: Stroke) = open.addStroke(stroke)

        override fun onBackspace() = open.backspace()

        override fun onClear() = open.clear()

        override fun onSpace() = open.space()

        override fun onEnter() = open.enter()

        override fun onPunctuation(key: Char) = open.punctuation(key)

        override fun onKeyboard() {
            actions?.close()
        }

        override fun onNoticeAction(action: NoticeAction) = perform(action)
    }

    private fun perform(action: NoticeAction) {
        when (action) {
            NoticeAction.DOWNLOAD, NoticeAction.IMPORT, NoticeAction.REDOWNLOAD -> context.startActivity(
                Intent(context, OptionalResourcesActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )

            NoticeAction.SWITCH_INPUT_METHOD ->
                context.getSystemService(InputMethodManager::class.java).showInputMethodPicker()
        }
    }

    private companion object {
        const val MATCH = FrameLayout.LayoutParams.MATCH_PARENT
    }
}
