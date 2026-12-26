package app.msime.android.services.translation

import app.msime.android.net.Cancellation
import app.msime.android.net.Endpoint
import app.msime.android.net.FailureKind
import app.msime.android.net.NetFeature
import app.msime.android.net.NetRefusal
import app.msime.android.net.NetRequest
import app.msime.android.net.NetResult
import app.msime.android.net.NetTimeouts
import java.io.File

class FakeScheduler : Scheduler {
    private class Task(val at: Long, val run: () -> Unit) {
        var cancelled = false
    }

    private val tasks = mutableListOf<Task>()
    var now = 0L

    override fun schedule(delayMillis: Long, task: () -> Unit): Scheduled {
        val scheduled = Task(now + delayMillis, task)
        tasks.add(scheduled)
        return Scheduled { scheduled.cancelled = true }
    }

    fun advance(millis: Long) {
        now += millis
        val due = tasks.filter { it.at <= now }
        tasks.removeAll(due)
        due.filterNot { it.cancelled }.forEach { it.run() }
    }
}

class Sent(val words: List<String>, val from: String, val to: String, val timeouts: NetTimeouts) {
    lateinit var respond: (NetResult) -> Unit
    val cancellation = Cancellation()

    fun answer(vararg translations: String) =
        respond(NetResult.Success(200, emptyMap(), translations.joinToString("\n").toByteArray()))

    fun fail() = respond(NetResult.Failure(FailureKind.TIMEOUT))

    fun refuse() = respond(NetResult.Refused(NetRefusal.SENSITIVE_INPUT))
}

class OnlineHarness(
    batchSize: Int = 10,
    requestMillis: Long = 2_000,
    budgetMillis: Long? = null,
    stopOnFailure: Boolean = false,
    cacheFile: File? = null
) {
    val scheduler = FakeScheduler()
    val sent = mutableListOf<Sent>()
    var updates = 0
    var configured = true
    private var pending: Sent? = null

    private val service = { id: String ->
        if (!configured || id == "none") {
            null
        } else {
            TranslationService(
                id = id,
                identity = "svc-$id",
                batchSize = batchSize,
                requestMillis = requestMillis,
                budgetMillis = budgetMillis,
                stopOnFailure = stopOnFailure,
                request = { words, from, to, timeouts ->
                    pending = Sent(words, from, to, timeouts)
                    NetRequest(
                        NetFeature.TRANSLATION,
                        id,
                        requireNotNull(Endpoint.builtIn("https://example.invalid/")),
                        timeouts
                    )
                },
                parse = { body, count -> body.split("\n").takeIf { it.size == count } }
            )
        }
    }

    val online = OnlineTranslator(
        services = service,
        send = { _, onResult ->
            val request = requireNotNull(pending)
            request.respond = onResult
            sent.add(request)
            request.cancellation
        },
        cache = TranslationCache(cacheFile),
        scheduler = scheduler,
        clock = { scheduler.now },
        onUpdated = { updates++ }
    )

    fun chinese(word: String, target: String = "en", provider: String = "tencent") =
        Wanted(TranslationQuery(word, Direction.FROM_CHINESE), provider, target)

    fun english(word: String, target: String = "zh", provider: String = "tencent") =
        Wanted(TranslationQuery(word, Direction.FROM_ENGLISH), provider, target)

    fun want(vararg words: String) = online.want(words.map { chinese(it) })

    fun settle() = scheduler.advance(500)

    fun cached(word: String) = online.cached(chinese(word))
}
