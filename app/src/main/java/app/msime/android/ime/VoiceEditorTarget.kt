package app.msime.android.ime

import app.msime.android.services.voice.VoiceTarget

class VoiceEditorTarget(private val editor: EditorGateway) : VoiceTarget {
    private var session = 0L
    private var visible = false
    private var composing = false
    private var rangeSeen = false

    fun editorStarted(restarting: Boolean) {
        if (!restarting || session == 0L) session++
        visible = true
    }

    fun shown() {
        visible = true
    }

    fun hidden() {
        visible = false
    }

    override fun current(): Long? = session.takeIf { visible && it > 0 && editor.connected }

    override fun preedit(text: String): Boolean {
        val accepted = editor.compose(text)
        composing = composing || accepted
        return accepted
    }

    override fun dropPreedit() {
        editor.compose("")
        editor.finishComposing()
        forget()
    }

    override fun keepPreedit() {
        editor.finishComposing()
        forget()
    }

    override fun commit(text: String) {
        editor.commit(text)
        forget()
    }

    fun cursorLeft(selectionStart: Int, selectionEnd: Int, composingStart: Int, composingEnd: Int): Boolean {
        if (!composing) return false
        if (composingStart < 0) return rangeSeen
        rangeSeen = true
        return selectionStart < composingStart || selectionEnd > composingEnd
    }

    private fun forget() {
        composing = false
        rangeSeen = false
    }
}
