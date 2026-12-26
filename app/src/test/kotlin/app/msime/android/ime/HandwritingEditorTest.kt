package app.msime.android.ime

import android.text.InputType
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HandwritingEditorTest {
    private val connection = BaseInputConnection(View(RuntimeEnvironment.getApplication()), true)
    private var inputType = InputType.TYPE_CLASS_TEXT
    private val gateway = EditorGateway(
        { connection },
        { EditorInfo().also { it.inputType = inputType } }
    )
    private var preedit: String? = null
    private val host = HandwritingEditor(gateway, { preedit }, { if (it == ',') "，" else it.toString() })

    private fun text() = connection.editable.toString()

    private fun composingText(): String {
        val editable = connection.editable!!
        val start = BaseInputConnection.getComposingSpanStart(editable)
        val end = BaseInputConnection.getComposingSpanEnd(editable)
        return if (start < 0) "" else editable.substring(start, end)
    }

    @Test
    fun aCommittedCharacterGoesInAheadOfTheCompositionWhichStays() {
        preedit = "ni"
        gateway.compose("ni")
        host.commit("好")
        assertEquals("好ni", text())
        assertEquals("ni", composingText())
    }

    @Test
    fun withoutACompositionTextIsSimplyAppended() {
        host.commit("好")
        host.space()
        host.punctuation(',')
        assertEquals("好 ，", text())
        assertEquals("", composingText())
    }

    @Test
    fun addressFieldsTakeTheAsciiMarkAsTheKeyboardDoes() {
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        host.punctuation(',')
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
        host.punctuation(',')
        assertEquals(",,", text())
    }

    @Test
    fun deleteRemovesTheCharacterBeforeTheComposition() {
        host.commit("好")
        preedit = "ni"
        gateway.compose("ni")
        host.deleteBeforeCursor()
        assertEquals("ni", text())
    }

    @Test
    fun deleteTakesAWholeEmojiBeforeTheComposition() {
        host.commit("\uD83D\uDE00")
        preedit = "ni"
        gateway.compose("ni")
        host.deleteBeforeCursor()
        assertEquals("ni", text())
    }
}
