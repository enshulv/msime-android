package app.msime.android.home

import android.content.Intent
import android.content.pm.PackageInfo
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import app.msime.android.R
import app.msime.android.community.CommunityActivity
import app.msime.android.dictionary.DictionaryActivity
import app.msime.android.settings.HomeHints
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsActivity
import app.msime.android.settings.SettingsStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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

private const val ENABLE = "启用键盘"
private const val SWITCH = "切换键盘"
private const val HINT = "下滑字母打符号"
private val ROWS = listOf("外观", "打字", "词库与短语", "皮肤社区", "设置")

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-420dpi", shadows = [PickerRecorder::class])
class HomePagesTest {
    private val app = RuntimeEnvironment.getApplication()

    @After
    fun forget() {
        PickerRecorder.shown = 0
    }

    private fun start(): ActivityController<HomeActivity> {
        val controller = Robolectric.buildActivity(HomeActivity::class.java).setup().visible()
        ShadowLooper.idleMainLooper()
        return controller
    }

    private fun open() = start().get()

    private fun ActivityController<HomeActivity>.leaveAndReturn(meanwhile: () -> Unit = {}) {
        windowFocusChanged(false)
        pause().stop()
        meanwhile()
        restart().start().resume()
        windowFocusChanged(true)
        ShadowLooper.idleMainLooper()
    }

    private fun HomeActivity.words(): List<String> = screen().filter { it.isNotEmpty() }

    private fun HomeActivity.test(): EditText = findViewById(R.id.test_input)

    private fun HomeActivity.keyboardRequested(): Boolean =
        shadowOf(getSystemService(InputMethodManager::class.java)).isSoftInputVisible

    private fun HomeActivity.started(): String? = shadowOf(this).nextStartedActivity?.component?.className

    @Test
    fun aKeyboardThatIsNotEnabledLeavesOnlyOneButton() {
        val home = open()

        assertEquals(listOf(ENABLE), home.words())

        home.tap(ENABLE)

        assertEquals(Settings.ACTION_INPUT_METHOD_SETTINGS, shadowOf(home).nextStartedActivity?.action)
        assertEquals(0, PickerRecorder.shown)
    }

    @Test
    fun anEnabledKeyboardThatIsNotCurrentTurnsTheButtonIntoTheSwitch() {
        enableThisKeyboard()
        val home = open()

        assertEquals(listOf(SWITCH), home.words())
        assertEquals("arriving does not raise the picker", 0, PickerRecorder.shown)

        home.tap(SWITCH)

        assertEquals(1, PickerRecorder.shown)
    }

    @Test
    fun comingBackFromEnablingRaisesThePickerOnce() {
        val controller = start()
        controller.get().tap(ENABLE)

        controller.leaveAndReturn(::enableThisKeyboard)

        assertEquals(listOf(SWITCH), controller.get().words())
        assertEquals(1, PickerRecorder.shown)

        controller.windowFocusChanged(false)
        controller.windowFocusChanged(true)
        controller.leaveAndReturn()

        assertEquals(1, PickerRecorder.shown)
    }

    @Test
    fun comingBackWithoutEnablingRaisesNothingLaterEither() {
        val controller = start()
        controller.get().tap(ENABLE)

        controller.leaveAndReturn()
        controller.leaveAndReturn(::enableThisKeyboard)

        assertEquals(0, PickerRecorder.shown)
    }

    @Test
    fun aPageRebuiltWhileTheSystemListIsOpenStillRaisesThePicker() {
        val first = start()
        first.get().tap(ENABLE)
        val saved = Bundle()
        first.saveInstanceState(saved).pause().stop().destroy()
        enableThisKeyboard()

        val second = Robolectric.buildActivity(HomeActivity::class.java).create(saved).start().resume().visible()
        second.windowFocusChanged(true)
        ShadowLooper.idleMainLooper()

        assertEquals(1, PickerRecorder.shown)
    }

    @Test
    fun choosingTheKeyboardInThePickerTurnsThePageIntoTheReadyOne() {
        enableThisKeyboard()
        val controller = start()

        controller.windowFocusChanged(false)
        selectThisKeyboard()
        controller.windowFocusChanged(true)
        ShadowLooper.idleMainLooper()

        assertTrue("${controller.get().words()}", controller.get().words().containsAll(ROWS))
    }

    @Test
    fun theReadyPageSaysItsNameOnceAndListsBareRows() {
        selectThisKeyboard()
        HomeHints(app).swipeHintDone()

        val home = open()

        assertEquals(listOf("水杉输入法") + ROWS, home.words())
        assertEquals("试打", (home.test().parent.parent as com.google.android.material.textfield.TextInputLayout).hint)
    }

    @Test
    fun theTryOutFieldSitsInNoCard() {
        selectThisKeyboard()

        val around = generateSequence(open().test().parent) { (it as? View)?.parent }

        assertFalse(around.any { it is com.google.android.material.card.MaterialCardView })
    }

    @Test
    fun eachRowOpensItsPage() {
        selectThisKeyboard()
        val expected = mapOf(
            "外观" to (SettingsActivity::class.java to "APPEARANCE"),
            "打字" to (SettingsActivity::class.java to "LANGUAGE"),
            "词库与短语" to (DictionaryActivity::class.java to null),
            "皮肤社区" to (CommunityActivity::class.java to null),
            "设置" to (SettingsActivity::class.java to null)
        )
        for ((row, target) in expected) {
            val home = open()
            home.tap(row)
            val intent: Intent = shadowOf(home).nextStartedActivity
            assertEquals(row, target.first.name, intent.component?.className)
            assertEquals(row, target.second, intent.getStringExtra(SettingsActivity.EXTRA_PAGE))
        }
    }

    @Test
    fun anOldEditionAddsOnlyOneRowAfterTheOthers() {
        shadowOf(app.packageManager).installPackage(PackageInfo().apply { packageName = "app.msime.android.wubi" })

        assertEquals(listOf(ENABLE, "导入旧版数据"), open().words())

        selectThisKeyboard()
        HomeHints(app).swipeHintDone()

        assertEquals(listOf("水杉输入法") + ROWS + "导入旧版数据", open().words())
    }

    @Test
    fun theFirstReadyVisitPutsTheCursorInTheFieldAndAsksForTheKeyboard() {
        selectThisKeyboard()
        val first = start()
        first.windowFocusChanged(true)
        ShadowLooper.idleMainLooper()

        assertTrue(first.get().test().isFocused)
        assertTrue(first.get().keyboardRequested())

        app.getSystemService(InputMethodManager::class.java)
            .hideSoftInputFromWindow(first.get().test().windowToken, 0)
        first.pause().stop().destroy()
        val second = start()
        second.windowFocusChanged(true)
        ShadowLooper.idleMainLooper()

        assertFalse(second.get().test().isFocused)
        assertFalse(second.get().keyboardRequested())
    }

    @Test
    fun aVisitBeforeTheKeyboardIsReadyDoesNotSpendTheFirstOne() {
        enableThisKeyboard()
        val controller = start()
        assertFalse(controller.get().keyboardRequested())

        controller.windowFocusChanged(false)
        selectThisKeyboard()
        controller.windowFocusChanged(true)
        ShadowLooper.idleMainLooper()

        assertTrue(controller.get().test().isFocused)
        assertTrue(controller.get().keyboardRequested())
    }

    @Test
    fun theSwipeHintStaysUntilItIsClosedAndThenNeverComesBack() {
        selectThisKeyboard()
        assertTrue(HINT in open().words())
        val home = open()

        val close = home.findViewById<View>(R.id.swipe_hint_close)
        assertEquals("关闭", close.contentDescription)
        close.performClick()

        assertFalse(HINT in home.words())
        assertFalse(HINT in open().words())
    }

    @Test
    fun theSwipeHintGoesOnceTheGestureHasBeenUsed() {
        selectThisKeyboard()
        val controller = start()
        assertTrue(HINT in controller.get().words())

        HomeHints(app).swipeHintDone()
        controller.windowFocusChanged(false)
        controller.windowFocusChanged(true)
        ShadowLooper.idleMainLooper()

        assertFalse(HINT in controller.get().words())
    }

    @Test
    fun theSwipeHintIsNotShownWhenSwipingDownTypesNoSymbol() {
        selectThisKeyboard()
        for (direction in listOf(SettingsStore.SWIPE_SYMBOL_UP, SettingsStore.SWIPE_SYMBOL_NONE)) {
            SettingsStore(app).setInt(SettingKeys.AndroidSwipeSymbolDirection.STORAGE, direction)
            assertFalse("$direction", HINT in open().words())
        }
    }

    @Test
    fun nothingOfTheReadyPageStaysBehindWhenAnotherKeyboardIsChosen() {
        selectThisKeyboard()
        val controller = start()

        controller.leaveAndReturn {
            Settings.Secure.putString(app.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD, "")
        }

        assertEquals(listOf(SWITCH), controller.get().words())
        assertNull(controller.get().window.decorView.findFocus()?.takeIf { it is EditText && it.isShown })
    }
}
