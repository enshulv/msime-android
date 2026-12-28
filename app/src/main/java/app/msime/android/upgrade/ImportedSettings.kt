package app.msime.android.upgrade

import android.content.SharedPreferences
import app.msime.android.clipboard.ClipboardHistory
import app.msime.android.settings.AsrProvider
import app.msime.android.settings.SettingCatalog
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.turnsOnSending

private const val PHRASES_CLOSED = "phrases_closed"
private const val CLOSED_BY_FAILURE = "closed_by_failure"
private val BEHIND_VOICE_INPUT =
    setOf(SettingKeys.VoiceInputAsrProvider.STORAGE, SettingKeys.VoiceInputPolishText.STORAGE)

internal class ImportedSettings(
    private val settings: SharedPreferences,
    private val state: SharedPreferences,
    private val sending: SendingRules,
    private val notes: UpgradeNotes,
    private val history: () -> ClipboardHistory
) {
    fun closePrivacyAfterFailure() {
        if (!state.contains(CLOSED_BY_FAILURE)) close()
    }

    fun mixesPhrasesIn(): Boolean = settings.all[SettingKeys.UtilityQuickPhraseCandidates.STORAGE] != false

    fun writeSettings(values: Map<String, Any>, privacy: Map<String, Boolean>) {
        val turningOn = SettingCatalog.entries.filter { entry ->
            val incoming = values[entry.storage]
            incoming != null && !settings.contains(entry.storage) && entry.turnsOnSending(entry.offline, incoming)
        }
        rewrite(values - turningOn.map { it.storage }.toSet(), privacy)
        val (services, switches) = turningOn.map { it.storage }.partition { it in BEHIND_VOICE_INPUT }
        val voiceOff = settings.all[SettingKeys.VoiceInputVoiceInput.STORAGE] != true
        val quiet = if (voiceOff) services else emptyList()
        rewrite(values.filterKeys { it in quiet }, emptyMap())
        val (harmless, loud) = switches.partition(::sendsNothingHere)
        rewrite(values.filterKeys { it in harmless }, emptyMap())
        notes.list((services - quiet.toSet() + loud).map { keptOff(it, values) })
    }

    private fun keptOff(key: String, values: Map<String, Any>): Note {
        val recognizer = values[SettingKeys.VoiceInputAsrProvider.STORAGE]?.toString()
        val cloud = recognizer?.takeIf { it != AsrProvider.LOCAL.id }
        return if (key == SettingKeys.VoiceInputVoiceInput.STORAGE && cloud != null) {
            Note(NoteKind.KEPT_OFF, "$key@$cloud")
        } else {
            Note(NoteKind.KEPT_OFF, key)
        }
    }

    fun rewrite(values: Map<String, Any>, privacy: Map<String, Boolean>) {
        var written = false
        sending.settings.rewrite { written = write(values, privacy) }
        check(written)
    }

    private fun sendsNothingHere(key: String): Boolean = when (key) {
        SettingKeys.VoiceInputVoiceInput.STORAGE ->
            !settings.getString(SettingKeys.VoiceInputAsrProvider.STORAGE, null).isNullOrEmpty() &&
                settings.contains(SettingKeys.VoiceInputPolishText.STORAGE) && sending.voiceSendsNothing()

        SettingKeys.SyncBackend.STORAGE -> settings.all[SettingKeys.SyncEnabled.STORAGE] != true

        SettingKeys.GeneralCandidateTranslations.STORAGE -> noService(SettingKeys.TranslationProvider.STORAGE)

        SettingKeys.GeneralEnglishCandidateTranslations.STORAGE ->
            noService(SettingKeys.TranslationEnglishProvider.STORAGE)

        else -> false
    }

    private fun noService(provider: String): Boolean = settings.all[provider].let { it == null || it == "none" }

    fun holds(disk: Webdav?): Boolean =
        disk != null && settings.getString(SettingKeys.SyncWebdavUrl.STORAGE, null) == disk.url

    private fun close() {
        val untouched = CLOSED_PRIVACY.keys.filterNot(settings::contains).toSet()
        state.edit().putStringSet(CLOSED_BY_FAILURE, untouched).commit()
        write(emptyMap(), CLOSED_PRIVACY.filterKeys { it in untouched })
    }

    fun reopen(): Set<String> {
        val closed = state.getStringSet(CLOSED_BY_FAILURE, null).orEmpty()
        if (closed.isEmpty()) return emptySet()
        val changed = closed.filter { settings.all[it] != CLOSED_PRIVACY[it] }.toSet()
        val editor = settings.edit()
        for (key in closed - changed) editor.remove(key)
        editor.commit()
        state.edit().remove(CLOSED_BY_FAILURE).commit()
        return changed
    }

    fun write(values: Map<String, Any>, privacy: Map<String, Boolean>): Boolean {
        val editor = settings.edit()
        for ((key, value) in values) {
            if (!settings.contains(key)) editor.put(key, value)
        }
        for ((key, allowed) in privacy) {
            if (!allowed || !settings.contains(key)) editor.putBoolean(key, allowed)
        }
        return editor.commit()
    }

    fun replace(values: Map<String, Any>) {
        val editor = settings.edit()
        for ((key, value) in values) editor.put(key, value)
        editor.commit()
    }

    private fun SharedPreferences.Editor.put(key: String, value: Any) {
        when (value) {
            is Boolean -> putBoolean(key, value)
            is Int -> putInt(key, value)
            else -> putString(key, value.toString())
        }
    }

    fun keepPhrasesOutOfCandidates() {
        val untouched = !settings.contains(SettingKeys.UtilityQuickPhraseCandidates.STORAGE)
        rewrite(mapOf(SettingKeys.UtilityQuickPhraseCandidates.STORAGE to false), emptyMap())
        if (untouched) state.edit().putBoolean(PHRASES_CLOSED, true).commit()
    }

    fun reopenPhrasesToCandidates() {
        if (!state.contains(PHRASES_CLOSED)) return
        if (settings.all[SettingKeys.UtilityQuickPhraseCandidates.STORAGE] == false) {
            var written = false
            sending.settings.rewrite {
                written = settings.edit().putBoolean(SettingKeys.UtilityQuickPhraseCandidates.STORAGE, true).commit()
            }
            check(written)
        }
        state.edit().remove(PHRASES_CLOSED).commit()
    }

    fun adoptClipboard(entries: List<ClipboardHistory.Entry>) {
        val history = history()
        history.setLimit(settings.getInt(SettingKeys.AndroidClipboardLimit.STORAGE, history.limit()))
        val refused = history.adopt(entries)
        if (refused > 0) notes.list(listOf(Note(NoteKind.CLIPBOARD_SKIPPED, refused)))
    }
}
