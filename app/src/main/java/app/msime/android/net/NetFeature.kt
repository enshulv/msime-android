package app.msime.android.net

enum class NetFeature(val followsInput: Boolean) {
    CLOUD(true),
    AI(true),
    TRANSLATION(true),
    VOICE(true),
    SYNC(false),
    UPDATE(false)
}

enum class NetRefusal { SWITCHED_OFF, SENSITIVE_INPUT }

fun interface NetGate {
    fun refusal(feature: NetFeature, connectionTest: Boolean): NetRefusal?
}
