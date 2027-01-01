package app.msime.android.net

const val COMMUNITY_ADDRESS = "https://api.msime.app"

enum class NetFeature(val followsInput: Boolean, val needsConsent: Boolean, val hasSwitch: Boolean = true) {
    CLOUD(true, true),
    AI(true, true),
    TRANSLATION(true, true),
    TYPED_TRANSLATION(true, true),
    VOICE(true, true),
    SYNC(false, true),
    COMMUNITY(false, true, hasSwitch = false),
    UPDATE(false, false),
    DOWNLOAD(false, false)
}

enum class NetRefusal { SWITCHED_OFF, NEEDS_CONSENT, SENSITIVE_INPUT }
