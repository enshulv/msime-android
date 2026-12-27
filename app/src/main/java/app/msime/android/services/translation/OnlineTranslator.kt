package app.msime.android.services.translation

import app.msime.android.net.Cancellation
import app.msime.android.net.NetRequest
import app.msime.android.net.NetResult
import app.msime.android.net.NetTimeouts

fun interface Scheduled {
    fun cancel()
}

fun interface Scheduler {
    fun schedule(delayMillis: Long, task: () -> Unit): Scheduled
}

data class Wanted(val query: TranslationQuery, val provider: String, val target: String)

class OnlineTranslator(
    private val services: (String) -> TranslationService?,
    private val send: (NetRequest, (NetResult) -> Unit) -> Cancellation,
    private val cache: TranslationCache,
    private val scheduler: Scheduler,
    private val clock: () -> Long,
    private val onUpdated: () -> Unit
) {
    private class Backoff(val failures: Int, val until: Long)

    private var shown: Any? = null
    private var waiting: Scheduled? = null
    private val backoffs = HashMap<TranslationKey, Backoff>()
    private val flights = HashMap<TranslationKey, Batch>()

    fun want(wanted: List<Wanted>, showing: Any = wanted) {
        if (showing == shown) return
        shown = showing
        waiting?.cancel()
        waiting = if (wanted.isEmpty()) null else scheduler.schedule(DEBOUNCE_MILLIS) { dispatch(wanted) }
    }

    fun cached(wanted: Wanted): String? {
        val service = services(wanted.provider) ?: return null
        return cache.get(key(service, wanted))
    }

    private fun key(service: TranslationService, wanted: Wanted) =
        TranslationKey(service.identity, wanted.target, wanted.query.direction, wanted.query.word)

    private fun dispatch(wanted: List<Wanted>) {
        val groups = wanted.distinct()
            .filter { acceptable(it.query) }
            .groupBy { Triple(it.provider, it.query.direction, it.target) }
        for ((group, words) in groups) {
            val (provider, direction, target) = group
            val service = services(provider) ?: continue
            val keys = words.map { key(service, it) }.filter { needed(it) }
            if (keys.isEmpty()) continue
            val batch = Batch(service, direction, target, keys)
            keys.forEach { flights[it] = batch }
            batch.sendFrom(0)
        }
    }

    private fun acceptable(query: TranslationQuery): Boolean {
        val word = query.word
        if (word.codePointCount(0, word.length) > WORD_LIMIT || word.any { it.isISOControl() }) return false
        return when (query.direction) {
            Direction.FROM_CHINESE -> containsHan(word) && !word.codePoints().anyMatch { isEmoji(it) }
            Direction.FROM_ENGLISH -> isLatinPhrase(word)
        }
    }

    private fun isEmoji(codePoint: Int) =
        codePoint in 0x1F000..0x1FAFF || codePoint in 0x2600..0x27BF || codePoint in 0x2B00..0x2BFF ||
            codePoint == 0xFE0F

    private fun needed(key: TranslationKey): Boolean = cache.get(key) == null &&
        clock() >= (backoffs[key]?.until ?: Long.MIN_VALUE) &&
        flights[key]?.alive() != true

    private fun fail(key: TranslationKey) {
        val failures = (backoffs[key]?.failures ?: 0) + 1
        if (backoffs.size >= BACKOFF_LIMIT) backoffs.clear()
        backoffs[key] = Backoff(failures, clock() + BACKOFF_MILLIS.getOrElse(failures - 1) { BACKOFF_CEILING_MILLIS })
    }

    private inner class Batch(
        private val service: TranslationService,
        private val direction: Direction,
        private val target: String,
        private val keys: List<TranslationKey>
    ) {
        private val deadline = service.budgetMillis?.let { clock() + it }
        private val expiresAt = clock() + (service.budgetMillis ?: 0) + service.requestMillis + EXPIRY_MARGIN_MILLIS
        private var cancellation: Cancellation? = null
        private var turn = 0
        private var finished = false

        fun alive(): Boolean = !finished && cancellation?.cancelled != true && clock() < expiresAt

        fun sendFrom(offset: Int) {
            val remaining = deadline?.minus(clock())
            if (offset >= keys.size || (remaining != null && remaining <= 0)) return finish()
            val chunk = keys.subList(offset, offset + minOf(service.batchSize, keys.size - offset))
            val total = minOf(service.requestMillis, remaining ?: Long.MAX_VALUE)
            val from = if (direction == Direction.FROM_CHINESE) "zh" else "en"
            val timeouts = NetTimeouts(minOf(CONNECT_MILLIS, total), null, total)
            val request = service.request(chunk.map { it.word }, from, target, timeouts) ?: return finish()
            val sending = ++turn
            val sent = send(request) { answer(chunk, it, offset + chunk.size) }
            if (sending == turn) cancellation = sent
        }

        private fun answer(chunk: List<TranslationKey>, result: NetResult, next: Int) {
            val translations = when (result) {
                is NetResult.Success -> service.parse(String(result.body, Charsets.UTF_8), chunk.size)
                is NetResult.Failure -> null
                is NetResult.Refused, NetResult.Cancelled -> return finish()
            }
            var learned = false
            chunk.forEachIndexed { index, key ->
                val translation = clean(translations?.getOrNull(index))
                if (translation == null) {
                    fail(key)
                } else {
                    cache.put(key, translation)
                    backoffs.remove(key)
                    learned = true
                }
                if (flights[key] === this) flights.remove(key)
            }
            if (learned) onUpdated()
            if (translations == null && service.stopOnFailure) finish() else sendFrom(next)
        }

        private fun finish() {
            finished = true
            keys.forEach { if (flights[it] === this) flights.remove(it) }
        }
    }

    private fun clean(translation: String?): String? {
        if (translation == null || !wellFormed(translation)) return null
        return translation.replace(WHITESPACE, " ").trim().ifEmpty { null }
    }

    private fun wellFormed(text: String): Boolean = text.codePoints().noneMatch { it == 0xFFFD || it in 0xD800..0xDFFF }

    private companion object {
        const val DEBOUNCE_MILLIS = 500L
        const val CONNECT_MILLIS = 2_500L
        const val WORD_LIMIT = 40
        const val EXPIRY_MARGIN_MILLIS = 10_000L
        const val BACKOFF_LIMIT = 4096
        const val BACKOFF_CEILING_MILLIS = 480_000L
        val BACKOFF_MILLIS = listOf(15_000L, 30_000L, 60_000L, 120_000L, 240_000L)
        val WHITESPACE = Regex("[\\s\\u00A0\\u3000]+")
    }
}
