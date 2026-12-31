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
import app.msime.android.settings.SecretKeys
import app.msime.android.settings.SettingCatalog
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingPage
import app.msime.android.settings.SettingsActivity
import app.msime.android.settings.SettingsStore
import com.google.android.material.appbar.MaterialToolbar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

private const val WUBI = 2
private const val LINEAR = 3

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN")
class SettingPagesTest {
    private val app: Context = RuntimeEnvironment.getApplication()

    @Before
    fun fresh() {
        SettingsStore(app).raw().edit().clear().commit()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun open(page: SettingPage?, anchor: String? = null): SettingsActivity {
        val intent = Intent(app, SettingsActivity::class.java)
        if (page != null) intent.putExtra(SettingsActivity.EXTRA_PAGE, page.name)
        if (anchor != null) intent.putExtra(SettingsActivity.EXTRA_ANCHOR, anchor)
        return Robolectric.buildActivity(SettingsActivity::class.java, intent).setup().get().also { idle() }
    }

    private fun seen(view: View): Sequence<View> = sequence {
        if (view.visibility != View.VISIBLE) return@sequence
        yield(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) yieldAll(seen(view.getChildAt(i)))
    }

    private fun SettingsActivity.content(): ViewGroup = findViewById(R.id.settings_content)

    private fun SettingsActivity.texts() = seen(content()).filterIsInstance<TextView>().map { it.text.toString() }
        .toList()

    private fun SettingsActivity.rows() = seen(content()).mapNotNull { it.tag as? String }.toList()

    private fun SettingsActivity.headers(): List<String> = (0 until content().childCount)
        .map(content()::getChildAt)
        .filter { it is TextView && it.visibility == View.VISIBLE }
        .map { (it as TextView).text.toString() }

    private fun SettingsActivity.holder(key: String): ViewGroup =
        checkNotNull(content().findViewWithTag<ViewGroup>(key)) { key }

    private fun SettingsActivity.usable(key: String): Boolean =
        holder(key).visibility == View.VISIBLE && holder(key).getChildAt(0).isEnabled

    private fun SettingsActivity.reason(key: String): String = (holder(key).getChildAt(1) as TextView).text.toString()

    private fun everySettingApplies() {
        SettingsStore(app).setInt(SettingKeys.InputSchema.STORAGE, WUBI)
        SettingsStore(app).setInt(SettingKeys.FrequencyAdjustmentMode.STORAGE, LINEAR)
    }

    @Test
    fun aPageListsEverySettingAndEntryThatBelongsToIt() {
        everySettingApplies()
        SettingsStore(app).setString(SettingKeys.VoiceInputAsrProvider.STORAGE, "openai")
        val external = ExternalEntries.load(app)

        for (page in SettingPage.entries) {
            val screen = open(page)
            val prerequisites = Prerequisites(app)
            val settings = SettingCatalog.entries.filter { it.page == page }
                .filterNot { prerequisites.of(it).hidden }
                .map { it.key }

            assertEquals(page.name, settings.sorted(), screen.rows().sorted())
            val shown = screen.texts()
            val missing = external.filter { it.item.page == page }.map { it.item.title }.filterNot { it in shown }
            assertEquals(page.name, emptyList<String>(), missing)
            assertEquals(page.name, emptyList<String>(), shown.filter { "高级设置" in it })
        }
    }

    @Test
    fun theGroupsKeepTheirOrderAndEachNameHeadsOneOfThem() {
        everySettingApplies()
        SettingsStore(app).setString(SettingKeys.VoiceInputAsrProvider.STORAGE, "doubao")
        SettingsStore(app).setString(SettingKeys.TranslationProvider.STORAGE, "tencent")
        val expected = mapOf(
            SettingPage.LANGUAGE to listOf("打字方案", "打字习惯", "日语", "五笔", "标点与空格", "辅助码", "九宫格"),
            SettingPage.CANDIDATES to
                listOf("打字", "候选里混什么", "整句与补全", "纠错", "混入内容", "学习", "快捷模式", "英文"),
            SettingPage.KEYBOARD to listOf("键盘", "按键反馈", "按键与手势", "手写"),
            SettingPage.APPEARANCE to listOf("大小与间距", "主题", "文字", "按键", "候选条", "字体"),
            SettingPage.VOICE to
                listOf("语音输入", "服务密钥", "润色", "录音", "识别接口", "豆包", "润色细节"),
            SettingPage.ONLINE to
                listOf("联网候选", "翻译框", "候选翻译", "翻译密钥", "翻译", "AI 联想", "网络与密钥"),
            SettingPage.DATA to listOf("词库与备份", "隐私", "剪贴板与扩展"),
            SettingPage.HARDWARE to listOf("常用按键", "选字与翻页", "快捷键")
        )

        for ((page, headers) in expected) assertEquals(page.name, headers, open(page).headers())
    }

    @Test
    fun aPageCarriesItsCommonAndItsRareRowsTogether() {
        val screen = open(SettingPage.KEYBOARD)

        assertTrue(screen.usable(SettingKeys.AndroidKeyboardType.KEY))
        assertTrue(screen.usable(SettingKeys.AndroidLongPressDelay.KEY))
        assertTrue(screen.usable(SettingKeys.AndroidVibrateLongMs.KEY))
        assertFalse(screen.texts().any { it.endsWith(" 项") })
    }

    @Test
    fun aLinkToARowLeadsToThePageThatListsItWithTheRestOfThePage() {
        val screen = open(SettingPage.KEYBOARD, anchor = SettingKeys.AndroidLongPressDelay.KEY)

        assertTrue(screen.usable(SettingKeys.AndroidLongPressDelay.KEY))
        assertTrue(screen.usable(SettingKeys.AndroidKeyboardType.KEY))
        assertEquals("键盘", screen.findViewById<MaterialToolbar>(R.id.toolbar).title.toString())
        assertNull(screen.findViewById<MaterialToolbar>(R.id.toolbar).subtitle)
    }

    @Test
    fun theServicesCanBeSetUpBeforeVoiceInputIsTurnedOn() {
        SettingsStore(app).setString(SettingKeys.VoiceInputAsrProvider.STORAGE, "openai")
        SettingsStore(app).setBool(SettingKeys.VoiceInputPolishText.STORAGE, true)
        SettingsStore(app).setString(SettingKeys.VoiceInputPolishProvider.STORAGE, "openai")
        val screen = open(SettingPage.VOICE)

        assertTrue(screen.usable(SettingKeys.VoiceInputVoiceInput.KEY))
        assertTrue(screen.usable(SettingKeys.VoiceInputAsrProvider.KEY))
        assertTrue(screen.usable("voice_input.asr_token_openai"))
        assertTrue(screen.usable("voice_input.polish_token_openai"))
        assertTrue("测试配置与查询模型" in screen.texts())
    }

    @Test
    fun onlyTheKeysOfTheChosenTranslationServicesAreListed() {
        SettingsStore(app).setBool(SettingKeys.GeneralCandidateTranslations.STORAGE, true)
        SettingsStore(app).setString(SettingKeys.TranslationProvider.STORAGE, "tencent")
        SettingsStore(app).setString(SettingKeys.TranslationEnglishProvider.STORAGE, "niutrans")
        val screen = open(SettingPage.ONLINE)

        assertTrue(screen.usable(SettingKeys.TranslationProvider.KEY))
        assertTrue(screen.usable(SecretKeys.TencentTmtSecretId.KEY))
        assertTrue(screen.usable(SecretKeys.NiutransApikey.KEY))
        assertFalse(SecretKeys.AliyunMtSecretKey.KEY in screen.rows())
        assertFalse(SettingKeys.CustomTranslationEndpoint.KEY in screen.rows())
        assertTrue("AI 服务商与密钥" in screen.texts())
    }

    @Test
    fun theStrengthOfTheVibrationNamesBothDurationsItDependsOn() {
        val store = SettingsStore(app)
        store.setString(SettingKeys.AndroidHapticMode.STORAGE, "on")
        store.setInt(SettingKeys.AndroidVibrateMs.STORAGE, 0)
        store.setInt(SettingKeys.AndroidVibrateLongMs.STORAGE, 0)

        val screen = open(SettingPage.KEYBOARD)

        val reason = screen.reason(SettingKeys.AndroidVibrateAmplitude.KEY)
        assertFalse(screen.usable(SettingKeys.AndroidVibrateAmplitude.KEY))
        assertTrue(reason, "「按键震动时长」" in reason)
        assertTrue(reason, "「长按震动时长」" in reason)
    }

    @Test
    fun theAboutPageKeepsItsThreeGroupsAndDataLeadsWithDictionaries() {
        val about = open(SettingPage.ABOUT).headers()
        val data = open(SettingPage.DATA).headers()

        assertEquals("帮助", about.first())
        assertTrue("反馈与交流" in about)
        assertEquals("关于", about.last())
        assertEquals("词库与备份", data.first())
        assertTrue(data.indexOf("隐私") < data.indexOf("剪贴板与扩展"))
    }

    @Test
    fun homeSearchRemainsVisibleWhileBrowsingLowerGroups() {
        val home = open(null)
        val scroll = home.findViewById<android.widget.ScrollView>(R.id.settings_scroll)
        scroll.measure(
            View.MeasureSpec.makeMeasureSpec(411, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(620, View.MeasureSpec.EXACTLY)
        )
        scroll.layout(0, 0, 411, 620)
        scroll.scrollTo(0, 900)
        idle()
        val bar = home.findViewById<EditText>(R.id.settings_search).parent as View
        var top = 0f
        var view = bar
        while (view !== scroll) {
            top += view.y
            view = view.parent as View
        }
        assertEquals(scroll.scrollY.toFloat(), top, 1f)
    }

    @Test
    fun tappingTheSearchIconFocusesTheField() {
        val home = open(null)
        val field = home.findViewById<EditText>(R.id.settings_search)
        val bar = field.parent as ViewGroup
        field.clearFocus()
        val idleBackground = bar.background
        bar.getChildAt(0).performClick()
        assertTrue(field.hasFocus())
        assertTrue(idleBackground !== bar.background)
    }

    @Test
    fun keyboardSectionsBelongToAppearanceAndOldLinksStillOpenIt() {
        val home = open(null)
        assertFalse("屏幕键盘" in home.texts())
        val appearance = requireNotNull(DesignPages.of("appearance"))
        assertEquals(appearance, DesignPages.of("screenkb"))
        assertEquals(
            listOf("布局", "尺寸", "按键", "九键", "反馈"),
            appearance.sections.takeLast(5).map { app.getString(requireNotNull(it.titleRes)) }
        )
    }

    @Test
    fun aSearchResultNamesOnlyItsPageAndLeadsToTheRow() {
        val home = open(null)
        home.findViewById<EditText>(R.id.settings_search).setText("长按震动时长")
        idle()
        assertTrue(home.texts().toString(), "外观" in home.texts())
        assertEquals(emptyList<String>(), home.texts().filter { "高级" in it })

        val screen = open(SettingPage.KEYBOARD, anchor = SettingKeys.AndroidVibrateLongMs.KEY)

        assertTrue(SettingKeys.AndroidVibrateLongMs.KEY in screen.rows())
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
    fun aReasonThatPointsAtAnotherPageNamesOnlyThePage() {
        val shown = SettingCatalog.entries.single {
            it.key == SettingKeys.HelpcodeShowQpHelpcodeInCandidateWindow.KEY
        }

        val paging = SettingCatalog.entries.single { it.key == SettingKeys.HelpcodePagingHelpcodeBrackets.KEY }
        SettingsStore(app).setBool(SettingKeys.HelpcodeQuanpinHelpcode.STORAGE, true)

        val elsewhere = Prerequisites(app).of(paging)

        assertEquals("打开「快捷键」页的「方括号翻页」后可用", elsewhere.message)
        SettingsStore(app).setBool(SettingKeys.HelpcodeQuanpinHelpcode.STORAGE, false)
        assertEquals("打开「全拼辅助码」后可用", Prerequisites(app).of(shown).message)
    }
}
