package app.msime.android.ime

import app.msime.android.handwriting.HandwritingHost

class HandwritingEditor(
    private val editor: EditorGateway,
    private val preedit: () -> String?,
    private val punctuationText: (Char) -> String,
    private val finishPicked: () -> String = { "" }
) : HandwritingHost {
    override fun commit(text: String) {
        val picked = finishPicked()
        val composing = preedit()
        if (editor.commit(picked + text) && !composing.isNullOrEmpty()) editor.compose(composing)
    }

    override fun deleteBeforeCursor() {
        editor.deleteCharacter()
    }

    override fun space() = commit(" ")

    override fun enter() = editor.enter()

    override fun punctuation(key: Char) = commit(mark(key))

    fun mark(key: Char): String = typedMark(editor.policy == TextPolicy.LITERAL, key, punctuationText)
}
