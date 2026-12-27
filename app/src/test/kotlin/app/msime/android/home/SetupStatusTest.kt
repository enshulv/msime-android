package app.msime.android.home

import android.app.Activity
import android.content.Context
import android.provider.Settings
import android.view.inputmethod.InputMethodInfo
import android.view.inputmethod.InputMethodManager
import app.msime.android.settings.SettingsActivity
import com.google.common.collect.ImmutableList
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

private const val OFF = "水杉输入法还没有启用，现在打字用不上它。"
private const val ENABLE = "去启用"
private const val ELSEWHERE = "已经启用，但现在用的是别的键盘。"
private const val SWITCH = "切换键盘"

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN", shadows = [PickerRecorder::class])
class SetupStatusTest {
    private val application = RuntimeEnvironment.getApplication()
    private val pages: List<Class<out Activity>> = listOf(HomeActivity::class.java, SettingsActivity::class.java)

    @After
    fun forget() {
        PickerRecorder.shown = 0
    }

    private fun enable() {
        val manager = application.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        val ours = InputMethodInfo(application.packageName, "MSIMEInputService", "msime", null)
        shadowOf(manager).setEnabledInputMethodInfoList(ImmutableList.of(ours))
    }

    private fun select() {
        val ours = "${application.packageName}/.MSIMEInputService"
        Settings.Secure.putString(application.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD, ours)
    }

    private fun <T : Activity> open(page: Class<T>): ActivityController<T> {
        val controller = Robolectric.buildActivity(page).setup()
        ShadowLooper.idleMainLooper()
        return controller
    }

    private fun each(check: (Activity) -> Unit) = pages.forEach { check(open(it).get()) }

    @Test
    fun aKeyboardThatIsNotEnabledSaysSoAndLeadsToTheSystemList() = each { page ->
        assertTrue("${page.screen()}", page.screen().contains(OFF))
        assertFalse(page.screen().contains(ELSEWHERE))

        page.tap(ENABLE)

        assertEquals(Settings.ACTION_INPUT_METHOD_SETTINGS, shadowOf(page).nextStartedActivity?.action)
    }

    @Test
    fun anEnabledKeyboardThatIsNotCurrentLeadsToThePicker() {
        enable()

        each { page ->
            assertTrue("${page.screen()}", page.screen().contains(ELSEWHERE))
            assertFalse(page.screen().contains(OFF))

            page.tap(SWITCH)
        }

        assertEquals(pages.size, PickerRecorder.shown)
    }

    @Test
    fun aCurrentKeyboardShowsNoStatus() {
        enable()
        select()

        each { page ->
            val words = page.screen()
            assertFalse("$words", words.any { it in listOf(OFF, ENABLE, ELSEWHERE, SWITCH) })
        }
    }

    @Test
    fun comingBackFromTheSystemListShowsTheNewState() = pages.forEach { type ->
        shadowOf(application.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
            .setEnabledInputMethodInfoList(ImmutableList.of())
        val controller = open(type)
        controller.pause().stop()

        enable()
        controller.restart().start().resume()
        ShadowLooper.idleMainLooper()

        val words = controller.get().screen()
        assertTrue("$words", words.contains(ELSEWHERE) && !words.contains(OFF))
    }

    @Test
    fun closingThePickerShowsTheNewState() {
        enable()

        pages.forEach { type ->
            Settings.Secure.putString(application.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD, "")
            val page = open(type).get()

            assertTrue("${page.screen()}", page.screen().contains(ELSEWHERE))

            select()
            page.onWindowFocusChanged(true)
            ShadowLooper.idleMainLooper()

            assertFalse("${page.screen()}", page.screen().contains(ELSEWHERE))
        }
    }
}
