package app.msime.android.settings.ui

import android.content.Context
import android.content.Intent
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.TextView
import app.msime.android.R
import app.msime.android.settings.SettingCatalog
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingPage
import app.msime.android.settings.SettingsActivity
import app.msime.android.settings.SettingsStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN")
class SettingLevelsTest {
    private val app: Context = RuntimeEnvironment.getApplication()

    @Before
    fun fresh() {
        SettingsStore(app).raw().edit().clear().commit()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun open(page: SettingPage?, anchor: String? = null, advanced: Boolean = false): SettingsActivity {
        val intent = Intent(app, SettingsActivity::class.java)
        if (page != null) intent.putExtra(SettingsActivity.EXTRA_PAGE, page.name)
        if (anchor != null) intent.putExtra(SettingsActivity.EXTRA_ANCHOR, anchor)
        if (advanced) intent.putExtra("advanced", true)
        return Robolectric.buildActivity(SettingsActivity::class.java, intent).setup().get().also { idle() }
    }

    private fun tree(view: View): Sequence<View> = sequence {
        yield(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) yieldAll(tree(view.getChildAt(i)))
    }

    private fun seen(view: View): Sequence<View> = sequence {
        if (view.visibility != View.VISIBLE) return@sequence
        yield(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) yieldAll(seen(view.getChildAt(i)))
    }

    private fun SettingsActivity.content(): View = findViewById(R.id.settings_content)

    private fun SettingsActivity.texts() = seen(content()).filterIsInstance<TextView>().map { it.text.toString() }
        .toList()

    private fun SettingsActivity.rows() = seen(content()).mapNotNull { it.tag as? String }.toList()

    private fun SettingsActivity.row(key: String): ViewGroup? = content().findViewWithTag(key)

    private fun SettingsActivity.usable(key: String): Boolean {
        val holder = checkNotNull(row(key)) { key }
        return holder.visibility == View.VISIBLE && holder.getChildAt(0).isEnabled
    }

    private fun SettingsActivity.click(title: String) {
        generateSequence(seen(content()).first { it is TextView && it.text.toString() == title }) { it.parent as? View }
            .first { it.hasOnClickListeners() }
            .performClick()
        idle()
    }

    private fun on(key: String) = SettingsStore(app).setBool(key, true)

    @Test
    fun aPageListsItsBasicRowsAndEndsWithTheWayToTheRest() {
        val screen = open(SettingPage.KEYBOARD)

        val rows = screen.rows()
        assertTrue(rows.toString(), SettingKeys.AndroidKeyboardType.KEY in rows)
        assertFalse(rows.toString(), SettingKeys.AndroidLongPressDelay.KEY in rows)
        assertFalse(rows.toString(), SettingKeys.AndroidVibrateLongMs.KEY in rows)
        assertEquals("高级设置", screen.texts().dropLast(1).last())
        assertEquals("10 项", screen.texts().last())

        screen.click("高级设置")

        val started = shadowOf(screen).nextStartedActivity
        assertEquals("KEYBOARD", started.getStringExtra(SettingsActivity.EXTRA_PAGE))
        assertTrue(started.getBooleanExtra("advanced", false))
    }

    @Test
    fun theAdvancedViewListsOnlyWhatThePageLeftOut() {
        val screen = open(SettingPage.KEYBOARD, advanced = true)

        val rows = screen.rows()
        assertTrue(rows.toString(), SettingKeys.AndroidLongPressDelay.KEY in rows)
        assertFalse(rows.toString(), SettingKeys.AndroidKeyboardType.KEY in rows)
        assertFalse(rows.toString(), SettingKeys.AndroidVibrateLongMs.KEY in rows)
        assertFalse("高级设置" in screen.texts())
    }

    @Test
    fun aPageWithNothingAdvancedOffersNoSuchRow() {
        assertFalse("高级设置" in open(SettingPage.ABOUT).texts())
    }

    @Test
    fun aLinkToAnAdvancedRowOpensTheViewThatHasIt() {
        val screen = open(SettingPage.KEYBOARD, anchor = SettingKeys.AndroidLongPressDelay.KEY)

        assertTrue(screen.usable(SettingKeys.AndroidLongPressDelay.KEY))
    }

    @Test
    fun lettersStillBeingSpelledDoNotReportThatNothingMatches() {
        val home = open(null)
        val field = home.findViewById<EditText>(R.id.settings_search)
        val nothing = home.getString(R.string.nothing_found)

        val keyboard = field.onCreateInputConnection(EditorInfo())
        keyboard.setComposingText("mo'hu", 1)
        idle()
        assertFalse(home.texts().toString(), nothing in home.texts())

        keyboard.commitText("不存在的设置项", 1)
        idle()
        assertTrue(home.texts().toString(), nothing in home.texts())
    }

    @Test
    fun aSettingThatNoPageListsIsFoundBySearchAndCanBeChangedFromThere() {
        val home = open(null)
        home.findViewById<EditText>(R.id.settings_search).setText("长按震动时长")
        idle()
        assertTrue(home.texts().toString(), "键盘 › 高级设置" in home.texts())

        val screen = open(SettingPage.KEYBOARD, anchor = SettingKeys.AndroidVibrateLongMs.KEY)
        assertTrue(screen.usable(SettingKeys.AndroidVibrateLongMs.KEY))
    }

    @Test
    fun withVoiceInputOffTheVoicePageIsOnlyItsSwitch() {
        val screen = open(SettingPage.VOICE)

        assertEquals(listOf(SettingKeys.VoiceInputVoiceInput.KEY), screen.rows())
        assertEquals(
            listOf("语音输入"),
            screen.texts().filter { it == "语音输入" || it == "测试配置与查询模型" || it == "服务密钥" || it == "润色" }
                .distinct()
        )
        assertTrue("高级设置" in screen.texts())
    }

    @Test
    fun onlyTheChosenServiceAsksForItsKey() {
        on(SettingKeys.VoiceInputVoiceInput.STORAGE)
        SettingsStore(app).setString(SettingKeys.VoiceInputAsrProvider.STORAGE, "openai")

        val screen = open(SettingPage.VOICE)

        val rows = screen.rows()
        assertEquals(
            listOf("voice_input.asr_token_openai"),
            rows.filter { it.startsWith("voice_input.asr_token_") }
        )
        assertFalse(SettingKeys.VoiceInputLocalAsrModel.KEY in rows)
        assertEquals(emptyList<String>(), rows.filter { it.startsWith("voice_input.polish_token_") })
        assertTrue("测试配置与查询模型" in screen.texts())
        assertFalse("润色" in screen.texts().filter { it == "润色密钥（DeepSeek）" })
    }

    @Test
    fun aKeyReachedFromSearchSaysWhatToTurnOnFirst() {
        val screen = open(SettingPage.VOICE, anchor = "voice_input.polish_token_openai")

        val holder = checkNotNull(screen.row("voice_input.polish_token_openai"))
        assertEquals(View.VISIBLE, holder.visibility)
        assertFalse(holder.getChildAt(0).isEnabled)
        assertTrue((holder.getChildAt(1) as TextView).text.toString().contains("「语音输入」"))
    }

    @Test
    fun translationServicesAppearOnceTranslationIsOn() {
        assertFalse(SettingKeys.TranslationProvider.KEY in open(SettingPage.ONLINE).rows())

        on(SettingKeys.GeneralCandidateTranslations.STORAGE)
        SettingsStore(app).setString(SettingKeys.TranslationProvider.STORAGE, "tencent")

        val rows = open(SettingPage.ONLINE).rows()
        assertTrue(SettingKeys.TranslationProvider.KEY in rows)
        assertEquals(
            listOf("tencent_tmt.secret_id", "tencent_tmt.secret_key"),
            rows.filter { it.contains("secret") || it.contains("apikey") || it.contains("api_key") }
        )
    }

    @Test
    fun aReasonThatPointsAtAnAdvancedRowSaysWhereItIs() {
        val shown = SettingCatalog.entries.single {
            it.key == SettingKeys.HelpcodeShowQpHelpcodeInCandidateWindow.KEY
        }

        val elsewhere = Prerequisites(app).of(shown.copy(page = SettingPage.KEYBOARD))

        assertEquals("打开「语言与输入」页高级设置里的「全拼辅助码」后可用", elsewhere.message)
    }

    @Test
    fun theOldDataPageOfSettingsLeadsWithDictionariesAndBackup() {
        val texts = open(SettingPage.DATA).texts()

        assertTrue(texts.toString(), texts.indexOf("词库与备份") < texts.indexOf("隐私"))
    }
}
