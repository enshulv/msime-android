/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.services.translation

import app.msime.android.net.Cancellation
import app.msime.android.net.Endpoint
import app.msime.android.net.NetFeature
import app.msime.android.net.NetRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveTranslatorTest {
    private val scheduler = FakeScheduler()
    private val sent = mutableListOf<Sent>()
    private val features = mutableListOf<NetFeature>()
    private var configured = true
    private lateinit var asked: Sent

    private val live = LiveTranslator(
        services = { service(it).takeIf { configured } },
        send = ::send,
        scheduler = scheduler,
        changed = {}
    )

    private fun service(id: String) = TranslationService(
        id = id,
        identity = id,
        batchSize = 1,
        requestMillis = 2_500,
        budgetMillis = null,
        stopOnFailure = false,
        request = { words, from, to, timeouts ->
            asked = Sent(words, from, to, timeouts)
            val endpoint = checkNotNull(Endpoint.builtIn("https://example.invalid/"))
            NetRequest(NetFeature.TRANSLATION, id, endpoint, timeouts)
        },
        parse = { body, _ -> listOf(body) }
    )

    private fun send(request: NetRequest, answered: (app.msime.android.net.NetResult) -> Unit): Cancellation {
        features += request.feature
        asked.respond = answered
        sent += asked
        return asked.cancellation
    }

    private fun show(text: String, source: String = "auto", target: String = "en") =
        live.show(Passage(text, "custom", source, target))

    private fun pause() = scheduler.advance(400)

    @Test
    fun theWholeTextIsSentOnceTypingPauses() {
        show("你好")
        scheduler.advance(399)
        show("你好世界")
        scheduler.advance(399)
        assertEquals(0, sent.size)
        scheduler.advance(1)
        assertEquals(listOf("你好世界"), sent.single().words)
        assertEquals("zh" to "en", sent.single().let { it.from to it.to })
        assertEquals(listOf(NetFeature.TYPED_TRANSLATION), features)
        assertEquals(LiveTranslation.Working, live.state)
        sent.single().answer("Hello world")
        assertEquals(LiveTranslation.Done("Hello world"), live.state)
    }

    @Test
    fun anAnswerToTextThatHasSinceChangedIsDropped() {
        show("你好")
        pause()
        show("你好世界")
        assertTrue(sent.single().cancellation.cancelled)
        sent.single().answer("Hello")
        assertEquals(LiveTranslation.Working, live.state)
    }

    @Test
    fun textAlreadyInTheTargetLanguageOrWithoutWordsIsNotSent() {
        show("hello")
        assertEquals(LiveTranslation.Done("hello"), live.state)
        for (source in listOf("auto", "zh", "fr")) {
            show("2026! 😀", source)
            assertEquals(LiveTranslation.Done("2026! 😀"), live.state)
        }
        pause()
        assertEquals(0, sent.size)
    }

    @Test
    fun goingBackToEarlierTextAnswersFromMemoryUntilForgotten() {
        show("你好")
        pause()
        sent.single().answer("Hello")
        show("你")
        show("你好")
        assertEquals(LiveTranslation.Done("Hello"), live.state)
        live.forget()
        assertEquals(LiveTranslation.Nothing, live.state)
        show("你好")
        assertEquals(LiveTranslation.Working, live.state)
    }

    @Test
    fun aFailureWaitsForARetry() {
        show("你好")
        pause()
        sent.single().fail()
        assertEquals(LiveTranslation.Failed, live.state)
        scheduler.advance(10_000)
        assertEquals(1, sent.size)
        live.hurry()
        assertEquals(LiveTranslation.Working, live.state)
        sent.last().answer("Hello")
        assertEquals(LiveTranslation.Done("Hello"), live.state)
    }

    @Test
    fun hurryingSendsWithoutThePauseAndOnlyOnce() {
        show("你好")
        live.hurry()
        live.hurry()
        pause()
        assertEquals(1, sent.size)
    }

    @Test
    fun aServiceThatIsNotSetUpFails() {
        configured = false
        show("你好")
        pause()
        assertEquals(LiveTranslation.Failed, live.state)
    }

    @Test
    fun emptyTextClearsTheTranslation() {
        show("你好")
        live.show(null)
        pause()
        assertEquals(LiveTranslation.Nothing, live.state)
        assertEquals(0, sent.size)
    }
}
