package app.msime.android.settings.ui

import android.content.Context
import app.msime.android.R
import app.msime.android.settings.LocalizedCatalog
import app.msime.android.settings.SettingControl
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.ToolbarSettings

class PageSummaries(private val context: Context) {
    private val store = SettingsStore(context)
    private val entries by lazy { LocalizedCatalog.entries(context).associateBy { it.key } }

    fun of(page: DesignPage): String = when (page.id) {
        "input" -> input()
        "helpcode" -> helpcode()
        "ai" -> suggestions()
        "translation" -> translation()
        "appearance" -> joined(label(SettingKeys.AppearanceThemeMode.KEY), label(SettingKeys.AndroidKeyboardType.KEY))
        "toolbar" -> context.getString(R.string.summary_toolbar, toolCount())
        "voice" -> switched(SettingKeys.VoiceInputVoiceInput.KEY, SettingKeys.VoiceInputAsrProvider.KEY)
        "handwriting" -> switched(SettingKeys.AndroidHandwritingEnabled.KEY, SettingKeys.AndroidHandwritingLanguage.KEY)
        else -> context.getString(page.summaryRes)
    }

    private fun input(): String {
        val japanese = on(SettingKeys.InputMode.KEY)
        val language = label(if (japanese) SettingKeys.InputMode.KEY else SettingKeys.InputSchema.KEY)
        val adjusted = when {
            japanese -> SettingKeys.FrequencyAdjustmentJapaneseMode.KEY
            position(SettingKeys.InputSchema.KEY) == WUBI -> SettingKeys.FrequencyAdjustmentWubiMode.KEY
            else -> SettingKeys.FrequencyAdjustmentMode.KEY
        }
        return joined(language, context.getString(R.string.summary_ranking, label(adjusted)))
    }

    private fun toolCount(): Int = ToolbarSettings(store).placedTools()

    private fun helpcode(): String {
        val shuangpin = listOf(
            SettingKeys.HelpcodeShuangpinHelpcode.KEY,
            SettingKeys.HelpcodeShuangpinMidSentenceHelpcode.KEY,
            SettingKeys.HelpcodeShuangpinDirectHelpcode.KEY
        )
        return state(
            listOf(
                R.string.design_section_helpcode_quanpin to on(SettingKeys.HelpcodeQuanpinHelpcode.KEY),
                R.string.design_section_helpcode_shuangpin to shuangpin.any(::on)
            ).filter { it.second }.map { (name, _) -> context.getString(name) }
        )
    }

    private fun suggestions(): String = state(
        listOf(
            SettingKeys.AssociationSentenceWordlattice.KEY to R.string.design_section_sentence,
            SettingKeys.GeneralCloudCandidates.KEY to R.string.design_section_cloud,
            SettingKeys.AiAssistantEnabled.KEY to R.string.design_section_ai_assistant
        ).filter { (key, _) -> on(key) }.map { (_, name) -> context.getString(name) }
    )

    private fun translation(): String = state(
        listOfNotNull(
            context.getString(R.string.design_section_translate_box).takeIf { on(SettingKeys.AndroidTranslateBox.KEY) }
        ) + listOf(
            SettingKeys.GeneralCandidateTranslations.KEY to
                (R.string.summary_from_chinese to SettingKeys.TencentTmtTargetLanguage.KEY),
            SettingKeys.GeneralEnglishCandidateTranslations.KEY to
                (R.string.summary_from_english to SettingKeys.TranslationEnglishTargetLanguage.KEY)
        ).filter { (key, _) -> on(key) }.map { (_, shown) -> context.getString(shown.first, label(shown.second)) }
    )

    private fun switched(key: String, detail: String): String = if (on(key)) label(detail) else off()

    private fun state(parts: List<String>): String = if (parts.isEmpty()) off() else joined(*parts.toTypedArray())

    private fun joined(vararg parts: String): String = parts.joinToString(" · ")

    private fun off(): String = context.getString(R.string.summary_off)

    private fun stored(key: String): Any = StoredSettings.read(store.raw(), entries.getValue(key))

    private fun on(key: String): Boolean = stored(key) == true

    private fun choice(key: String) = entries.getValue(key).control as SettingControl.Choice

    private fun position(key: String): Int = choice(key).values.indexOf(stored(key))

    private fun label(key: String): String = choice(key).labels.getOrElse(position(key)) { "" }

    private companion object {
        const val WUBI = 2
    }
}
