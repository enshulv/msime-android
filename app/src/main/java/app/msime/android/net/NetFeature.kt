package app.msime.android.net

enum class NetFeature(val followsInput: Boolean, val needsConsent: Boolean) {
    CLOUD(true, true),
    AI(true, true),
    TRANSLATION(true, true),
    VOICE(true, true),
    SYNC(false, true),
    UPDATE(false, false),
    DOWNLOAD(false, false)
}

enum class NetRefusal { SWITCHED_OFF, NEEDS_CONSENT, SENSITIVE_INPUT }
