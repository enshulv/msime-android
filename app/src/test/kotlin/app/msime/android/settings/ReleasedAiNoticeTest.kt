package app.msime.android.settings

import app.msime.android.R
import app.msime.android.settings.ui.DesignPages
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN")
class ReleasedAiNoticeTest {
    private fun assertPointsAtWhereToTurnItOn() {
        val resources = RuntimeEnvironment.getApplication().resources
        val notice = resources.getString(R.string.released_data_ai)
        val page = resources.getString(checkNotNull(DesignPages.pageOfKey(SettingKeys.AiAssistantEnabled.KEY)).titleRes)
        val switch = LocalizedCatalog.entries(RuntimeEnvironment.getApplication())
            .first { it.key == SettingKeys.AiAssistantEnabled.KEY }
            .title
        for (name in listOf(page, switch, resources.getString(R.string.ai_account_title))) {
            assertTrue("$name is not in: $notice", notice.contains(name))
        }
    }

    @Test
    fun theLeftBehindAssistantSaysWhereToTurnItOn() = assertPointsAtWhereToTurnItOn()

    @Test
    @Config(sdk = [34], qualifiers = "en")
    fun theEnglishNoticeSaysTheSame() = assertPointsAtWhereToTurnItOn()
}
