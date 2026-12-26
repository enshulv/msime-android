package app.msime.android.services.translation

import app.msime.android.net.Endpoint
import app.msime.android.services.ALIYUN_ADDRESS
import app.msime.android.services.BILIBILI_ADDRESS
import app.msime.android.services.NIUTRANS_ADDRESS
import app.msime.android.services.TENCENT_ADDRESS

class TranslationEndpoints(
    val bilibili: Endpoint = builtIn(BILIBILI_ADDRESS),
    val tencent: Endpoint = builtIn(TENCENT_ADDRESS),
    val aliyun: Endpoint = builtIn(ALIYUN_ADDRESS),
    val niutrans: Endpoint = builtIn(NIUTRANS_ADDRESS)
) {
    private companion object {
        fun builtIn(address: String): Endpoint = requireNotNull(Endpoint.builtIn(address))
    }
}

class TranslationServices(
    private val preferences: () -> TranslationPreferences,
    private val account: (String) -> String?,
    private val ai: () -> AiTranslationTarget?,
    private val epochMillis: () -> Long,
    private val nonce: () -> String,
    private val endpoints: TranslationEndpoints = TranslationEndpoints()
) : (String) -> TranslationService? {
    private var builtFor: TranslationPreferences? = null
    private val built = HashMap<String, TranslationService?>()

    override fun invoke(id: String): TranslationService? {
        val current = preferences()
        if (current != builtFor) {
            refresh()
            builtFor = current
        }
        if (id !in built) built[id] = create(id, current)
        return built[id]
    }

    fun refresh() = built.clear()

    private fun create(id: String, current: TranslationPreferences): TranslationService? = when (id) {
        "bilibili" -> bilibili(endpoints.bilibili, current.bilibiliModel)
        "tencent" -> tencent(endpoints.tencent, current.tencentRegion, account, epochMillis)
        "aliyun" -> aliyun(endpoints.aliyun, account, epochMillis, nonce)
        "niutrans" -> niutrans(endpoints.niutrans, account, epochMillis)
        "custom" -> deepLx(current.customEndpoint)
        "ai" -> ai()?.let(::aiService)
        else -> null
    }
}
