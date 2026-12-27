package app.msime.android.ime

import android.view.inputmethod.InputConnection
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VoiceEditorTargetTest {
    private val calls = mutableListOf<String>()
    private var accepts = true
    private var connected = true

    private val connection = Proxy.newProxyInstance(
        InputConnection::class.java.classLoader,
        arrayOf(InputConnection::class.java)
    ) { _, method, args ->
        val first = args?.firstOrNull()
        calls.add(if (first == null) method.name else "${method.name} $first")
        accepts
    } as InputConnection

    private val target = VoiceEditorTarget(EditorGateway({ connection.takeIf { connected } }, { null }))

    @Test
    fun thereIsNoTargetUntilTheKeyboardShowsForAnEditor() {
        assertNull(target.current())
        target.editorStarted(restarting = false)
        assertEquals(1L, target.current())
        target.hidden()
        assertNull(target.current())
        target.shown()
        assertEquals(1L, target.current())
    }

    @Test
    fun anotherEditorIsAnotherTargetButARestartIsNot() {
        target.editorStarted(restarting = false)
        target.editorStarted(restarting = true)
        assertEquals(1L, target.current())
        target.editorStarted(restarting = false)
        assertEquals(2L, target.current())
    }

    @Test
    fun aLostConnectionIsNoTarget() {
        target.editorStarted(restarting = false)
        connected = false
        assertNull(target.current())
    }

    @Test
    fun preeditCommitAndDropWriteTheComposingText() {
        assertTrue(target.preedit("今天"))
        target.commit("今天。")
        assertEquals(listOf("setComposingText 今天", "commitText 今天。"), calls)
        calls.clear()
        target.preedit("好")
        target.dropPreedit()
        assertEquals(listOf("setComposingText 好", "setComposingText ", "finishComposingText"), calls)
        calls.clear()
        target.keepPreedit()
        assertEquals(listOf("finishComposingText"), calls)
    }

    @Test
    fun anEditorThatRefusesComposingTextSaysSo() {
        accepts = false
        assertFalse(target.preedit("今天"))
    }

    @Test
    fun theCursorLeavingTheComposingTextIsNoticed() {
        assertFalse(target.cursorLeft(5, 5, -1, -1))
        target.preedit("今天")
        assertFalse(target.cursorLeft(2, 2, 0, 2))
        assertFalse(target.cursorLeft(0, 0, 0, 2))
        assertTrue(target.cursorLeft(7, 7, 0, 2))
    }

    @Test
    fun composingTextFinishedByTheApplicationCountsAsLeft() {
        target.preedit("今天")
        assertFalse(target.cursorLeft(2, 2, 0, 2))
        assertTrue(target.cursorLeft(9, 9, -1, -1))
    }

    @Test
    fun anEditorThatNeverReportsTheComposingRangeIsNotCountedAsLeft() {
        target.preedit("今天")
        assertFalse(target.cursorLeft(2, 2, -1, -1))
        assertFalse(target.cursorLeft(4, 4, -1, -1))
    }

    @Test
    fun updatesAfterThePreeditIsGoneAreIgnored() {
        target.preedit("今天")
        target.cursorLeft(2, 2, 0, 2)
        target.commit("今天")
        assertFalse(target.cursorLeft(9, 9, -1, -1))
    }
}
