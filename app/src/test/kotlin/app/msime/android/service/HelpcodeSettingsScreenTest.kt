package app.msime.android.service

import android.content.Intent
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import app.msime.android.settings.SettingPage
import app.msime.android.settings.SettingsActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN")
class HelpcodeSettingsScreenTest {
    private lateinit var screen: SettingsActivity

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun open(page: SettingPage? = null, advanced: Boolean = false) {
        val intent = Intent(application, SettingsActivity::class.java)
        if (page != null) intent.putExtra(SettingsActivity.EXTRA_PAGE, page.name)
        if (advanced) intent.putExtra(SettingsActivity.EXTRA_ADVANCED, true)
        screen = Robolectric.buildActivity(SettingsActivity::class.java, intent).setup().get()
        idle()
    }

    private fun descendants(view: View): Sequence<View> = sequence {
        yield(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) yieldAll(descendants(view.getChildAt(i)))
    }

    private fun views() = descendants(screen.findViewById(android.R.id.content))

    private fun texts() = views().filterIsInstance<TextView>().map { it.text.toString() }.toList()

    @Test
    fun everyHelpcodeChoiceHasExactlyOneRowInTheAdvancedLanguageView() {
        open(SettingPage.LANGUAGE, advanced = true)
        val shown = texts()
        val once = listOf(
            "辅助码方案",
            "全拼辅助码",
            "双拼末尾辅助码",
            "双拼直接辅助码",
            "自定义双拼方案",
            "双拼拼写显示"
        )
        for (title in once) assertEquals(title, 1, shown.count { it == title })
        for (gone in listOf("全拼辅助码方案", "双拼辅助码方案")) assertEquals(gone, 0, shown.count { it == gone })
    }

    @Test
    fun searchFindsTheSchemePagesByWhatTheyChange() {
        open()
        val field = views().filterIsInstance<EditText>().first()
        val wanted = mapOf(
            "全拼辅助码方案" to "辅助码方案",
            "双拼辅助码方案" to "辅助码方案",
            "自定义辅助码" to "辅助码方案",
            "翻页" to "Tab 翻页后输入辅助码",
            "双拼键位" to "自定义双拼方案"
        )
        for ((query, title) in wanted) {
            field.setText(query)
            idle()
            assertTrue("$query ${texts()}", title in texts())
        }
    }

    @Test
    fun choosingABuiltInLayoutOnTheLanguagePageLeavesTheCustomOne() {
        settingsPreferences().edit()
            .putString("android.shuangpin_custom", "custom/mine")
            .putInt("chinese_scheme", 1)
            .commit()
        open(SettingPage.LANGUAGE)
        val label = views().first { it is TextView && it.text.toString() == "双拼方案" }
        generateSequence(label) { it.parent as? View }.first { it.hasOnClickListeners() }.performClick()
        idle()
        val dialog = ShadowDialog.getLatestDialog() as AlertDialog
        shadowOf(dialog.listView).performItemClick(3)
        idle()
        assertEquals(3, settingsPreferences().getInt("shuangpin_scheme", -1))
        assertEquals("", settingsPreferences().getString("android.shuangpin_custom", null))
    }
}
