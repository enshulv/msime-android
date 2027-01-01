package app.msime.android.settings.ui

import android.content.Context
import app.msime.android.R
import app.msime.android.settings.SettingCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN")
class GuidanceTitlesTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    private data class Place(val title: String, val page: DesignPage)

    private fun setting(key: String): Place {
        val entry = SettingCatalog.entries.single { it.key == key }
        return Place(entry.title, checkNotNull(DesignPages.pageOfKey(key)))
    }

    private fun entry(activity: String): Place {
        val item = ExternalEntries.load(context).single { it.item.anchor == activity }.item
        return Place(item.title, checkNotNull(DesignPages.pageOfExternal(activity)))
    }

    private fun faq(question: String): String = listOf(R.array.faq_topics, R.array.help_topics)
        .flatMap { context.resources.getStringArray(it).toList() }
        .single { it.substringBefore('|') == question }

    private fun pointing(): List<Pair<String, List<Place>>> {
        val provider = setting("translation.provider")
        val chinese = setting("general.candidate_translations")
        val suggestions = listOf(setting("ai_assistant.enabled"), entry("app.msime.android.online.AiAccountActivity"))
        return listOf(
            context.getString(R.string.released_data_translation) to listOf(chinese, provider),
            context.getString(R.string.released_data_ai) to suggestions,
            context.getString(R.string.released_data_ai_gone) to suggestions,
            context.getString(R.string.released_data_phrases_in_candidates) to
                listOf(setting("utility.quick_phrase_candidates")),
            context.getString(R.string.released_data_translation_entries, 1) to
                listOf(chinese, setting("general.english_candidate_translations")),
            context.getString(R.string.released_data_translation_ai) to listOf(chinese, provider),
            context.getString(R.string.released_data_translation_ai_gone) to listOf(chinese, provider),
            context.getString(R.string.japanese_dictionary_missing) to
                listOf(entry("app.msime.android.home.OptionalResourcesActivity")),
            context.getString(R.string.need_built_in_theme) to
                listOf(entry("app.msime.android.home.SkinsActivity")),
            faq("选择方案") to listOf(
                setting("input.schema").copy(title = context.getString(R.string.design_schemes_title))
            ),
            faq("首字母打大写，为什么第一个候选是原样的字母？") to listOf(setting("android.uppercase_literal")),
            faq("九宫格怎么打英文？") to listOf(setting("android.nine_key_english"))
        )
    }

    @Test
    fun textThatSendsSomeoneToASettingNamesWhereItReallyIs() {
        for ((text, places) in pointing()) {
            for (place in places) {
                assertTrue("$text: ${place.title}", place.title in text)
                val page = context.getString(place.page.titleRes)
                assertTrue("$text: $page", page in text)
            }
            assertFalse(text, "高级设置" in text)
        }
    }

    @Test
    fun theMissingModelIsDownloadedOnThePageThatAsksForIt() {
        val models = entry("app.msime.android.home.OptionalResourcesActivity")
        assertTrue(models.title in context.getString(R.string.need_neural_model))
        for (key in listOf("association.sentence_neural_keyboard", "association.context_candidate_rerank")) {
            assertEquals(key, models.page, DesignPages.pageOfKey(key))
        }
    }

    @Test
    fun theAnswerAboutGoingOnlineNamesThePagesAsTheyAreCalled() {
        val answer = faq("它会联网吗？怎么开联网功能？")
        for (id in listOf("ai", "translation", "voice", "sync")) {
            val page = context.getString(checkNotNull(DesignPages.of(id)).titleRes)
            assertTrue(answer, "「$page」" in answer)
        }
    }
}
