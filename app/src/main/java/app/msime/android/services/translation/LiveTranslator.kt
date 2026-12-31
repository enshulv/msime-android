/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.services.translation

import app.msime.android.net.Cancellation
import app.msime.android.net.NetFeature
import app.msime.android.net.NetRequest
import app.msime.android.net.NetResult
import app.msime.android.net.NetTimeouts

private const val AUTO = "auto"
private const val PAUSE_MILLIS = 400L
private const val CONNECT_MILLIS = 2_500L
private const val LEAST_MILLIS = 6_000L
private const val REMEMBERED = 32

data class Passage(val text: String, val provider: String, val source: String, val target: String) {
    val language: String? get() = if (source == AUTO) guessLanguage(text) else source
}

sealed interface LiveTranslation {
    data object Nothing : LiveTranslation

    data object Working : LiveTranslation

    data object Failed : LiveTranslation

    data class Done(val text: String) : LiveTranslation
}

class LiveTranslator(
    private val services: (String) -> TranslationService?,
    private val send: (NetRequest, (NetResult) -> Unit) -> Cancellation,
    private val scheduler: Scheduler,
    private val changed: () -> Unit
) {
    var state: LiveTranslation = LiveTranslation.Nothing
        private set
    private var passage: Passage? = null
    private var waiting: Scheduled? = null
    private var sent: Cancellation? = null
    private var turn = 0
    private val remembered = object : LinkedHashMap<Passage, String>() {
        override fun removeEldestEntry(eldest: Map.Entry<Passage, String>?): Boolean = size > REMEMBERED
    }

    fun available(provider: String): Boolean = services(provider) != null

    fun show(next: Passage?) {
        if (next == passage) return
        abandon()
        passage = next
        val known = next?.let(::answerWithoutAsking)
        when {
            next == null || next.text.isBlank() -> become(LiveTranslation.Nothing)
            known != null -> become(LiveTranslation.Done(known))
            else -> await(next)
        }
    }

    fun hurry() {
        val asked = passage ?: return
        if (state == LiveTranslation.Failed) {
            become(LiveTranslation.Working)
        } else {
            waiting?.cancel() ?: return
        }
        ask(asked)
    }

    fun forget() {
        abandon()
        passage = null
        remembered.clear()
        state = LiveTranslation.Nothing
    }

    private fun answerWithoutAsking(asked: Passage): String? {
        val language = asked.language
        val asIs = language == null || language == asked.target || asked.text.none(Char::isLetter)
        return if (asIs) asked.text else remembered[asked]
    }

    private fun await(asked: Passage) {
        waiting = scheduler.schedule(PAUSE_MILLIS) { ask(asked) }
        become(LiveTranslation.Working)
    }

    private fun ask(asked: Passage) {
        waiting = null
        val service = services(asked.provider) ?: return become(LiveTranslation.Failed)
        val total = maxOf(service.requestMillis, LEAST_MILLIS)
        val language = checkNotNull(asked.language)
        val request = service.request(
            listOf(asked.text),
            language,
            asked.target,
            NetTimeouts(CONNECT_MILLIS, null, total)
        ) ?: return become(LiveTranslation.Failed)
        val mine = ++turn
        val sending = send(request.sentFor(NetFeature.TYPED_TRANSLATION)) {
            if (mine == turn) answer(service, asked, it)
        }
        if (mine == turn && state == LiveTranslation.Working) sent = sending
    }

    private fun answer(service: TranslationService, asked: Passage, result: NetResult) {
        sent = null
        val body = (result as? NetResult.Success)?.body?.let { String(it, Charsets.UTF_8) }
        val translation = tidied(body?.let { service.parse(it, 1) }?.singleOrNull())
        if (translation == null) return become(LiveTranslation.Failed)
        remembered[asked] = translation
        become(LiveTranslation.Done(translation))
    }

    private fun abandon() {
        turn++
        waiting?.cancel()
        waiting = null
        sent?.cancel()
        sent = null
    }

    private fun become(next: LiveTranslation) {
        state = next
        changed()
    }
}
