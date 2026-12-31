package app.msime.android.services

import android.content.Context
import app.msime.android.net.COMMUNITY_ADDRESS
import app.msime.android.net.Carries
import app.msime.android.net.Endpoint
import app.msime.android.net.NetFeature
import app.msime.android.net.NetworkGate
import app.msime.android.net.destinationOf
import app.msime.android.settings.AsrProvider
import app.msime.android.settings.NetworkConsent
import app.msime.android.settings.SecretKeys
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsRewrite
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.VoiceSettings
import app.msime.android.settings.choose
import app.msime.android.settings.read

typealias OnlineFeature = NetFeature

private const val NO_PROVIDER = "none"
private const val GOOGLE = "google"

private const val PLAIN = " http://"

private fun crossesTheNetworkInClear(destination: String): Boolean =
    PLAIN in destination && Endpoint.userSupplied(destination.split(' ')[1])?.isLoopback != true

class Destination(provider: String, private val endpoint: Endpoint, carries: Carries = Carries.TEXT) {
    val key: String = destinationOf(provider, endpoint, carries)

    val host: String get() = endpoint.shownHost
}

class Offer internal constructor(
    val feature: NetFeature,
    destinations: List<Destination>,
    internal val records: List<String>,
    val proxy: String?
) {
    val hosts: List<String> = destinations.map { it.host }.distinct()
}

class NetworkNotices(private val settings: SettingsStore, private val consent: NetworkConsent) : SettingsRewrite {
    constructor(context: Context) : this(SettingsStore(context), NetworkConsent(context))

    override fun rewrite(change: () -> Unit) {
        val before = NetFeature.entries.associateWith { records(destinations(it)) }
        try {
            change()
        } finally {
            before.filter { (feature, agreed) -> !agreed.containsAll(records(destinations(feature))) }
                .keys.forEach { consent.forget(it.name) }
        }
    }

    fun destinations(feature: NetFeature): List<Destination> = when (feature) {
        NetFeature.CLOUD -> at(GOOGLE, CLOUD_ADDRESS)
        NetFeature.AI -> ai(AiEndpoints.selected(settings))
        NetFeature.TRANSLATION -> onlineProviders(settings).flatMap(::translation)
        NetFeature.TYPED_TRANSLATION -> translation(settings.choose(SettingKeys.AndroidTranslateBoxProvider))
        NetFeature.VOICE -> voice()
        NetFeature.SYNC -> sync()
        NetFeature.COMMUNITY -> at("msime", COMMUNITY_ADDRESS)
        NetFeature.UPDATE, NetFeature.DOWNLOAD -> emptyList()
    }.distinctBy { it.key }

    fun agreed(feature: NetFeature): Boolean = records(destinations(feature)).all { consent.accepted(feature.name, it) }

    fun pending(feature: NetFeature): Boolean = feature.needsConsent && feature.hasSwitch &&
        switchedOn(settings, feature) && !agreed(feature)

    fun pending(): List<NetFeature> = NetFeature.entries.filter(::pending)

    fun offer(feature: NetFeature): Offer = offer(feature, destinations(feature))

    fun offerAi(provider: String): Offer = offer(NetFeature.AI, ai(provider))

    fun accept(offer: Offer): Boolean {
        if (records(destinations(offer.feature)) != offer.records) return false
        consent.accept(offer.feature.name, offer.records)
        return true
    }

    fun withdraw(feature: NetFeature) = consent.forget(feature.name)

    private fun offer(feature: NetFeature, destinations: List<Destination>): Offer {
        val records = records(destinations)
        val proxied = destinations.any { crossesTheNetworkInClear(it.key) } && settings.proxyMode() == "custom"
        return Offer(feature, destinations, records, settings.proxyServer().takeIf { proxied })
    }

    private fun records(destinations: List<Destination>): List<String> = destinations.map { recorded(settings, it.key) }

    private fun stored(key: String, default: String): String =
        settings.getString(key, null)?.ifEmpty { null } ?: default

    private fun at(provider: String, address: String, carries: Carries = Carries.TEXT): List<Destination> =
        listOfNotNull(Endpoint.userSupplied(address)?.let { Destination(provider, it, carries) })

    private fun ai(id: String) = at(id, AiEndpoints.endpoint(settings, id))

    private fun translation(id: String): List<Destination> = when (id) {
        "bilibili" -> at(id, BILIBILI_ADDRESS)
        "tencent" -> at(id, TENCENT_ADDRESS)
        "aliyun" -> at(id, ALIYUN_ADDRESS)
        "niutrans" -> at(id, NIUTRANS_ADDRESS)
        "custom" -> at(id, stored(SettingKeys.CustomTranslationEndpoint.STORAGE, ""))
        "ai" -> ai(AiEndpoints.generating(settings))
        else -> emptyList()
    }

    private fun voice(): List<Destination> {
        val voice = VoiceSettings(settings)
        val provider = voice.asrProvider
        val recognition = if (provider ==
            AsrProvider.LOCAL
        ) {
            emptyList()
        } else {
            at(provider.id, voice.asrEndpoint, Carries.AUDIO)
        }
        val polish =
            if (voice.polishEnabled) at(voice.polishProvider.id, voice.polishEndpoint) else emptyList()
        return recognition + polish
    }

    private fun sync(): List<Destination> {
        val backend = settings.choose(SettingKeys.SyncBackend)
        val key = when (backend) {
            "webdav" -> SecretKeys.SyncWebdavPassword.KEY
            "s3" -> SecretKeys.SyncS3SecretKey.KEY
            else -> return emptyList()
        }
        return at(backend, secretAddress(key, settings).orEmpty())
    }

    companion object {
        fun switchedOn(settings: SettingsStore, feature: NetFeature): Boolean = when (feature) {
            NetFeature.CLOUD -> settings.read(SettingKeys.GeneralCloudCandidates)

            NetFeature.AI -> settings.read(SettingKeys.AiAssistantEnabled)

            NetFeature.TRANSLATION -> onlineProviders(settings).isNotEmpty()

            NetFeature.TYPED_TRANSLATION -> settings.read(SettingKeys.AndroidTranslateBox)

            NetFeature.VOICE -> VoiceSettings(settings).enabled

            NetFeature.SYNC ->
                settings.read(SettingKeys.SyncEnabled)

            NetFeature.COMMUNITY, NetFeature.UPDATE, NetFeature.DOWNLOAD -> true
        }

        fun gate(context: Context, settings: SettingsStore, sensitive: () -> Boolean): NetworkGate {
            val consent = NetworkConsent(context)
            return NetworkGate(
                { feature, destination -> consent.accepted(feature.name, recorded(settings, destination)) },
                { switchedOn(settings, it) },
                sensitive
            )
        }

        private fun recorded(settings: SettingsStore, destination: String): String {
            if (!crossesTheNetworkInClear(destination)) return destination
            val mode = settings.proxyMode()
            val route = if (mode == "custom") "$mode ${settings.proxyServer()}" else mode
            return "$destination via $route"
        }

        private fun onlineProviders(settings: SettingsStore): List<String> {
            val chinese = settings.choose(SettingKeys.TranslationProvider)
            val english = settings.choose(SettingKeys.TranslationEnglishProvider)
            val chineseOn = settings.read(SettingKeys.GeneralCandidateTranslations)
            val englishOn = settings.read(SettingKeys.GeneralEnglishCandidateTranslations)
            return listOfNotNull(chinese.takeIf { chineseOn }, english.takeIf { englishOn })
                .filter { it != NO_PROVIDER }
                .distinct()
        }
    }
}
