package app.msime.android.settings

class VoiceSettings(private val store: SettingsStore) {
    val enabled: Boolean
        get() = store.read(SettingKeys.VoiceInputVoiceInput)

    val undecided: Boolean
        get() = !store.raw().contains(SettingKeys.VoiceInputVoiceInput.STORAGE)

    val asrProvider: AsrProvider
        get() {
            val id = store.choose(SettingKeys.VoiceInputAsrProvider)
            return AsrProvider.values().first { it.id == id }
        }

    val localModel: String
        get() = SettingKeys.VoiceInputLocalAsrModel.read(stored(SettingKeys.VoiceInputLocalAsrModel.STORAGE))

    val asrEndpoint: String
        get() = stored(SettingKeys.VoiceInputAsrEndpoint.STORAGE)?.trim() ?: asrProvider.endpoint

    fun asrAddress(provider: AsrProvider): String = if (provider == asrProvider) asrEndpoint else provider.endpoint

    fun polishAddress(provider: PolishProvider): String =
        if (provider == polishProvider) polishEndpoint else provider.endpoint

    val asrModel: String
        get() = stored(SettingKeys.VoiceInputAsrModel.STORAGE)?.trim().orEmpty().ifEmpty { asrProvider.model }

    val resourceId: String
        get() = stored(SettingKeys.VoiceInputAsrResourceId.STORAGE)?.trim().orEmpty()
            .ifEmpty { SettingKeys.VoiceInputAsrResourceId.DEFAULT }

    val doubaoAuthMode: String?
        get() = stored(SettingKeys.VoiceInputDoubaoAuthMode.STORAGE)
            ?.takeIf { it in SettingKeys.VoiceInputDoubaoAuthMode.VALUES }

    val doubaoItn: Boolean
        get() = store.read(SettingKeys.VoiceInputDoubaoEnableItn)

    val doubaoPunctuation: Boolean
        get() = store.read(SettingKeys.VoiceInputDoubaoEnablePunc)

    val doubaoSmoothing: Boolean
        get() = store.read(SettingKeys.VoiceInputDoubaoEnableDdc)

    val doubaoSecondPass: Boolean
        get() = store.read(SettingKeys.VoiceInputDoubaoEnableNonstream)

    val doubaoBoostingTable: String
        get() = stored(SettingKeys.VoiceInputDoubaoBoostingTableId.STORAGE)?.trim().orEmpty()

    val language: String
        get() = SettingKeys.VoiceInputLanguage.read(stored(SettingKeys.VoiceInputLanguage.STORAGE))

    val startSound: Boolean
        get() = store.read(SettingKeys.VoiceInputStartSound)

    val endSound: Boolean
        get() = store.read(SettingKeys.VoiceInputEndSound)

    val startVibration: Boolean
        get() = store.read(SettingKeys.AndroidVoiceStartVibration)

    val inlinePreedit: Boolean
        get() = store.read(SettingKeys.VoiceInputStreamInlinePreedit)

    val holdLock: Boolean
        get() = store.read(SettingKeys.VoiceInputHotkeyHoldSpaceLock)

    val polishEnabled: Boolean
        get() = store.read(SettingKeys.VoiceInputPolishText)

    val polishProvider: PolishProvider
        get() {
            val id = SettingKeys.VoiceInputPolishProvider.read(stored(SettingKeys.VoiceInputPolishProvider.STORAGE))
            return PolishProvider.values().first { it.id == id }
        }

    val polishEndpoint: String
        get() = stored(SettingKeys.VoiceInputPolishEndpoint.STORAGE)?.trim() ?: polishProvider.endpoint

    val polishModel: String
        get() = stored(SettingKeys.VoiceInputPolishModel.STORAGE)?.trim().orEmpty().ifEmpty { polishProvider.model }

    val polishThinking: String
        get() = SettingKeys.VoiceInputPolishThinking.read(stored(SettingKeys.VoiceInputPolishThinking.STORAGE))

    val promptId: String
        get() = SettingKeys.VoiceInputPolishPromptId.read(stored(SettingKeys.VoiceInputPolishPromptId.STORAGE))

    fun customPrompt(slot: Int): String {
        val key = when (slot) {
            1 -> SettingKeys.VoiceInputPolishPromptCustom1.STORAGE
            2 -> SettingKeys.VoiceInputPolishPromptCustom2.STORAGE
            3 -> SettingKeys.VoiceInputPolishPromptCustom3.STORAGE
            else -> return ""
        }
        return stored(key).orEmpty()
    }

    fun setAsrProvider(provider: AsrProvider) {
        val providers = AsrProvider.values()
        follow(SettingKeys.VoiceInputAsrEndpoint.STORAGE, provider.endpoint, providers.map { it.endpoint })
        follow(SettingKeys.VoiceInputAsrModel.STORAGE, provider.model, providers.map { it.model })
        store.setString(SettingKeys.VoiceInputAsrProvider.STORAGE, provider.id)
    }

    fun setPolishProvider(provider: PolishProvider) {
        val providers = PolishProvider.values()
        follow(SettingKeys.VoiceInputPolishEndpoint.STORAGE, provider.endpoint, providers.map { it.endpoint })
        follow(SettingKeys.VoiceInputPolishModel.STORAGE, provider.model, providers.map { it.model })
        store.setString(SettingKeys.VoiceInputPolishProvider.STORAGE, provider.id)
    }

    fun setAsrEndpoint(text: String) = store.setString(SettingKeys.VoiceInputAsrEndpoint.STORAGE, text.trim())

    fun setAsrModel(text: String) = store.setString(SettingKeys.VoiceInputAsrModel.STORAGE, text.trim())

    fun setPolishModel(text: String) = store.setString(SettingKeys.VoiceInputPolishModel.STORAGE, text.trim())

    private fun follow(key: String, value: String, defaults: List<String>) {
        val current = stored(key)?.trim().orEmpty()
        if (current.isEmpty() || current in defaults) store.setString(key, value)
    }

    private fun stored(key: String): String? = store.getString(key, null)
}
