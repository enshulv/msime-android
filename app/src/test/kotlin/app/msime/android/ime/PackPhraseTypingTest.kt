package app.msime.android.ime

import android.os.Looper
import android.view.inputmethod.EditorInfo
import app.msime.android.keyboard.KeyAction
import app.msime.android.packs.PackKind
import app.msime.android.packs.PackStore
import app.msime.android.packs.item
import app.msime.android.packs.phraseManifest
import app.msime.android.packs.writeZip
import app.msime.android.service.ServiceHarness
import app.msime.android.service.application
import app.msime.android.service.engineOrNull
import java.io.File
import java.util.concurrent.CountDownLatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PackPhraseTypingTest {
    private val store = PackStore.at(application.filesDir)

    private fun install(text: String) {
        val archive = File(application.cacheDir, "phrases.zip")
            .writeZip(listOf(item("plugin.toml", phraseManifest(text = text))))
        store.stage(archive, archive.name).commit()
    }

    private fun typed(keyboard: ServiceHarness): List<String> {
        keyboard.service.onStartInputView(EditorInfo(), false)
        awaitPacks()
        keyboard.type("dz")
        val shown = keyboard.service.engineOrNull!!.candidates().map { it.text }
        repeat(2) { keyboard.press(KeyAction.Delete) }
        return shown
    }

    @Test
    fun aPackTurnedOnWhileTheKeyboardRunsIsTypedAndGoesWhenTurnedOff() {
        val keyboard = ServiceHarness()
        install("示例路 2 号")
        assertFalse("示例路 2 号" in typed(keyboard))

        assertTrue(store.setEnabled(PackKind.PHRASE_TABLE, "demo", true))

        assertEquals("示例路 2 号", typed(keyboard)[1])

        assertTrue(store.setEnabled(PackKind.PHRASE_TABLE, "demo", false))

        assertFalse("示例路 2 号" in typed(keyboard))
    }

    @Test
    fun aReplacedPackIsTypedWithItsNewText() {
        install("示例路 2 号")
        assertTrue(store.setEnabled(PackKind.PHRASE_TABLE, "demo", true))
        val keyboard = ServiceHarness()
        assertTrue("示例路 2 号" in typed(keyboard))

        install("换过的示例路 30 号")

        val shown = typed(keyboard)
        assertTrue("换过的示例路 30 号" in shown)
        assertFalse("示例路 2 号" in shown)
    }

    @Test
    fun phrasesThatArriveInTheMiddleOfAWordWaitForItToEnd() {
        install("示例路 2 号")
        val keyboard = ServiceHarness()
        keyboard.service.onStartInputView(EditorInfo(), false)
        awaitPacks()
        assertTrue(store.setEnabled(PackKind.PHRASE_TABLE, "demo", true))
        val held = CountDownLatch(1)
        packReader.execute { held.await() }
        try {
            keyboard.service.onStartInputView(EditorInfo(), false)
            keyboard.type("dz")
        } finally {
            held.countDown()
        }
        awaitPacks()
        val shown = keyboard.candidateStrip.visibleCandidates().map { it.text }

        keyboard.keys.onCandidateSelected(1)

        assertEquals(shown[1], keyboard.committed.last())
        keyboard.type("dz")
        assertEquals("示例路 2 号", keyboard.candidateStrip.visibleCandidates()[1].text)
    }

    @Test
    fun packsAreReadAwayFromTheMainThread() {
        var reader: Thread? = null

        readPacks({ Thread.currentThread() }) { reader = it }
        awaitPacks()

        assertNotEquals(Looper.getMainLooper().thread, requireNotNull(reader))
    }

    @Test
    fun typingGoesOnWhileThePacksAreStillBeingRead() {
        install("示例路 2 号")
        assertTrue(store.setEnabled(PackKind.PHRASE_TABLE, "demo", true))
        val keyboard = ServiceHarness()
        val held = CountDownLatch(1)
        awaitPacks()
        install("换过的示例路 30 号")
        packReader.execute { held.await() }
        try {
            keyboard.service.onStartInputView(EditorInfo(), false)
            keyboard.type("dz")
            assertTrue("示例路 2 号" in keyboard.service.engineOrNull!!.candidates().map { it.text })
            repeat(2) { keyboard.press(KeyAction.Delete) }
        } finally {
            held.countDown()
        }
        assertTrue("换过的示例路 30 号" in typed(keyboard))
    }
}
