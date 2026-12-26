package app.msime.android.ime

import app.msime.android.core.MsimeEngine
import app.msime.android.net.Cancellation
import app.msime.android.net.Decoded
import app.msime.android.net.NetClient
import app.msime.android.net.NetFeature
import app.msime.android.net.NetRequest
import app.msime.android.net.NetResult
import app.msime.android.net.decode
import app.msime.android.privacy.PrivacyGate
import app.msime.android.services.NetworkNotices
import app.msime.android.services.ai.AiCache
import app.msime.android.services.ai.AiCacheKey
import app.msime.android.services.ai.AiContext
import app.msime.android.services.ai.AiOptions
import app.msime.android.services.ai.AiProviders
import app.msime.android.services.ai.ChatProtocol
import app.msime.android.services.ai.JEV
import app.msime.android.services.ai.JevProtocol
import app.msime.android.services.ai.PoolEntry
import app.msime.android.services.ai.ProviderTarget
import app.msime.android.services.cloud.CloudCandidates
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.read

fun interface Timer {
    fun after(millis: Long, action: () -> Unit): () -> Unit
}

interface SuggestionSink {
    fun busy(): Boolean

    fun candidates(): List<PoolEntry>

    fun submit(version: Long, source: String, text: String, annotation: String, placement: Int)

    fun promote(version: Long, chosen: String, pool: List<String>)
}

class ExternalSuggestions(
    private val settings: SettingsStore,
    private val providers: AiProviders,
    private val client: NetClient,
    private val context: AiContext,
    private val privacy: PrivacyGate,
    private val timer: Timer,
    private val sink: SuggestionSink,
    private val cloud: CloudCandidates = CloudCandidates()
) {
    private val cloudWords = HashMap<Pair<String, Boolean>, String>()
    private val aiAnswers = AiCache()
    private val timers = mutableListOf<() -> Unit>()
    private val requests = mutableListOf<Cancellation>()
    private var version: Long? = null
    private var selectingByParts = false
    private var resolved: Pair<List<String>, ProviderTarget?>? = null

    fun onComposition(snapshot: CompositionSnapshot?) {
        if (snapshot == null || snapshot.raw.isEmpty()) {
            selectingByParts = false
            abandon()
            return
        }
        if (snapshot.version == version) return
        abandon()
        version = snapshot.version
        if (selectingByParts || privacy.sensitive) return
        if (NetworkNotices.switchedOn(settings, NetFeature.CLOUD)) askCloud(snapshot)
        if (NetworkNotices.switchedOn(settings, NetFeature.AI)) askAi(snapshot)
    }

    fun onSelected(text: String, stillComposing: Boolean) {
        selectingByParts = stillComposing
        if (!privacy.sensitive) context.append(text)
    }

    fun onHidden() = abandon()

    fun onEditorChanged() {
        abandon()
        resolved = null
        selectingByParts = false
        context.clear()
    }

    fun close() {
        onEditorChanged()
        cloudWords.clear()
        aiAnswers.clear()
    }

    private fun abandon() {
        version = null
        timers.forEach { it() }
        timers.clear()
        requests.forEach(Cancellation::cancel)
        requests.clear()
    }

    private fun after(millis: Long, action: () -> Unit) {
        timers.add(timer.after(millis, action))
    }

    private fun <T : Any> send(request: NetRequest, parse: (String) -> T?, use: (T) -> Unit) {
        requests.add(
            client.send(request) { result ->
                if (result is NetResult.Success) {
                    val decoded = result.decode(parse)
                    if (decoded is Decoded.Value) use(decoded.value)
                }
            }
        )
    }

    private fun askCloud(snapshot: CompositionSnapshot) {
        val text = RequestRules.cloudText(snapshot) ?: return
        val japanese = snapshot.mode == MsimeEngine.MODE_JAPANESE
        val key = text to japanese
        var shown = cloudWords[key]
        shown?.let { submitCloud(snapshot.version, it) }
        after(CLOUD_DEBOUNCE) {
            send(cloud.request(text, japanese), cloud::parse) { word ->
                if (cloudWords.size >= AiCache.CAPACITY) cloudWords.clear()
                cloudWords[key] = word
                if (word != shown) submitCloud(snapshot.version, word)
                shown = word
            }
        }
    }

    private fun submitCloud(at: Long, word: String) {
        if (!sink.busy()) sink.submit(at, "cloud", word, CLOUD_NOTE, MsimeEngine.PLACEMENT_SECOND)
    }

    private fun askAi(snapshot: CompositionSnapshot) {
        val syllables = RequestRules.aiSyllables(snapshot) ?: return
        val target = currentTarget() ?: return
        if (target.id == JEV) {
            askSelector(snapshot.version, target, syllables)
            return
        }
        val options = AiOptions.from(settings)
        val key = cacheKey(target, options, syllables, emptyList())
        val remembered = aiAnswers[key]
        if (remembered != null) {
            submitAi(snapshot.version, options, remembered)
            return
        }
        after(AI_DEBOUNCE) {
            send(ChatProtocol.request(target, options, syllables, key.context), ChatProtocol::parse) { word ->
                aiAnswers[key] = word
                submitAi(snapshot.version, options, word)
            }
        }
    }

    private fun currentTarget(): ProviderTarget? {
        val id = providers.selected()
        val stamp = listOf(id, providers.endpoint(id), providers.model(id))
        resolved?.let { (seen, target) -> if (seen == stamp) return target }
        return providers.current().also { resolved = stamp to it }
    }

    private fun submitAi(at: Long, options: AiOptions, word: String) {
        if (sink.busy()) return
        val badge = if (options.whaleBadge) WHALE_NOTE else ROBOT_NOTE
        val placement = if (options.second) MsimeEngine.PLACEMENT_SECOND else MsimeEngine.PLACEMENT_PAGE_END
        sink.submit(at, "ai", word, badge, placement)
    }

    private fun askSelector(at: Long, target: ProviderTarget, syllables: List<String>) {
        val pool = JevProtocol.pool(sink.candidates(), syllables.size)
        if (pool.size < 2) return
        val key = cacheKey(target, AiOptions.from(settings), syllables, pool)
        val remembered = aiAnswers[key]
        if (remembered != null) {
            promote(at, remembered, pool)
            return
        }
        after(SELECTOR_DEBOUNCE) {
            send(JevProtocol.request(target, pool, syllables, key.context), { JevProtocol.parse(it, pool) }) { chosen ->
                aiAnswers[key] = chosen
                promote(at, chosen, pool)
            }
        }
    }

    private fun promote(at: Long, chosen: String, pool: List<String>) {
        if (!sink.busy()) sink.promote(at, chosen, pool)
    }

    private fun cacheKey(target: ProviderTarget, options: AiOptions, syllables: List<String>, pool: List<String>) =
        AiCacheKey(
            provider = target.id,
            endpoint = target.endpoint.address,
            model = target.model,
            thinking = options.thinking,
            prompt = options.prompt,
            syllables = syllables,
            context = context.text(),
            limit = options.limit,
            pool = pool
        )

    private companion object {
        const val CLOUD_DEBOUNCE = 500L
        const val AI_DEBOUNCE = 650L
        const val SELECTOR_DEBOUNCE = 200L
        const val CLOUD_NOTE = "☁️"
        const val ROBOT_NOTE = "🤖"
        const val WHALE_NOTE = "🐳"
    }
}
