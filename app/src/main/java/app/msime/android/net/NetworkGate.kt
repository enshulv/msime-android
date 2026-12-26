package app.msime.android.net

fun interface ConsentRecords {
    fun accepted(feature: NetFeature, destination: String): Boolean
}

class NetworkGate(
    private val consent: ConsentRecords,
    private val enabled: (NetFeature) -> Boolean,
    private val sensitive: () -> Boolean
) {
    fun refusal(request: NetRequest): NetRefusal? {
        val feature = request.feature
        return when {
            request.connectionTest -> null
            !enabled(feature) -> NetRefusal.SWITCHED_OFF
            feature.followsInput && sensitive() -> NetRefusal.SENSITIVE_INPUT
            feature.needsConsent && !consent.accepted(feature, request.destination) -> NetRefusal.NEEDS_CONSENT
            else -> null
        }
    }

    companion object {
        val TESTS_ONLY = NetworkGate({ _, _ -> false }, { false }, { false })

        val BUTTONS_ONLY = NetworkGate({ _, _ -> false }, { true }, { false })
    }
}
