package app.msime.android.ime

import app.msime.android.net.NetFeature
import app.msime.android.net.NetGate
import app.msime.android.net.NetRefusal

class NetworkGate(private val privacy: PrivacyGate, private val enabled: (NetFeature) -> Boolean) : NetGate {
    override fun refusal(feature: NetFeature, connectionTest: Boolean): NetRefusal? = when {
        connectionTest -> null
        !enabled(feature) -> NetRefusal.SWITCHED_OFF
        feature.followsInput && privacy.sensitive -> NetRefusal.SENSITIVE_INPUT
        else -> null
    }
}
