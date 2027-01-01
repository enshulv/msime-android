package app.msime.android.home

import android.content.pm.PackageInfo
import android.os.Bundle
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.TextView
import app.msime.android.R
import app.msime.android.settings.HomeHints
import app.msime.android.settings.SettingKeys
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
private val CHAT = listOf(
    "周末看树",
    "3 人",
    "今天 9:32",
    "苏小凡Channel",
    "水杉红了，周六去水杉园走走？",
    "拉面",
    "九点广华站集合怎么样"
)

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
    fun practiceMessagesStayInThePageAndKeepTheEditorReady() {
        selectThisKeyboard()
        val home = open()
        val field = home.test()
        val send = home.findViewById<View>(R.id.composer_send)
        val messages = home.findViewById<android.view.ViewGroup>(R.id.messages)
        val initial = messages.childCount
        field.setText(" ")
        assertFalse(send.isEnabled)
        val sample = home.getString(R.string.design_chat_placeholder)
        repeat(31) {
            field.setText(sample)
            assertTrue(send.isEnabled)
            send.performClick()
        }
        assertEquals(initial + 30, messages.childCount)
        val last = messages.getChildAt(messages.childCount - 1) as android.widget.TextView
        assertEquals(sample, last.text.toString())
        assertTrue(field.text.isEmpty())
        assertTrue(field.hasFocus())
        assertFalse(send.isEnabled)
        assertEquals(null, home.started())
    }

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

        assertTrue("${controller.get().words()}", controller.get().words().containsAll(CHAT))
    }

    @Test
    fun theReadyPageIsTheDesignChatWithTheTestInput() {
        selectThisKeyboard()

        val home = open()
        val words = home.words()

        for (line in CHAT) assertTrue(words.toString(), line in words)
        assertEquals("消息", home.test().hint?.toString())
    }

    @Test
    fun theChatPlaceholderUsesBodyTypeCentersAndStaysWhileFocusedEmpty() {
        selectThisKeyboard()
        val home = open()
        val field = home.test()
        assertEquals("消息", field.hint?.toString())
        val expected = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_SP,
            15.5f,
            home.resources.displayMetrics
        )
        assertEquals(expected, field.textSize, 0.01f)
        assertEquals(Gravity.CENTER_VERTICAL, field.gravity and Gravity.VERTICAL_GRAVITY_MASK)

        field.requestFocus()
        ShadowLooper.idleMainLooper()
        assertTrue(field.isFocused)
        assertEquals("消息", field.hint?.toString())
        assertTrue(field.isCursorVisible)
        assertTrue(field.text.isNullOrEmpty())

        field.setText("你好")
        ShadowLooper.idleMainLooper()
        field.setText("")
        ShadowLooper.idleMainLooper()
        assertEquals("消息", field.hint?.toString())
    }

    @Test
    fun theTryOutFieldSitsInNoCard() {
        selectThisKeyboard()

        val around = generateSequence(open().test().parent) { (it as? View)?.parent }

        assertFalse(around.any { it is com.google.android.material.card.MaterialCardView })
    }

    @Test
    fun theChatHeaderHasNoSettingsButton() {
        selectThisKeyboard()
        val home = open()
        val toolbar = home.findViewById<com.google.android.material.appbar.MaterialToolbar>(R.id.toolbar)
        assertEquals(0, toolbar.menu.size())
    }

    @Test
    fun anOldEditionAddsOnlyOneLineToEitherPage() {
        shadowOf(app.packageManager).installPackage(PackageInfo().apply { packageName = "app.msime.android.wubi" })

        val setup = open().words()
        assertEquals(1, setup.count { it == "导入旧版数据" })
        assertTrue(ENABLE in setup)

        selectThisKeyboard()
        val ready = open().words()
        assertEquals(1, ready.count { it == "导入旧版数据" })
        for (line in CHAT) assertTrue(ready.toString(), line in ready)
    }

    @Test
    fun everyVisitPutsTheCursorInTheFieldAndAsksForTheKeyboardOnce() {
        selectThisKeyboard()
        val first = start()
        first.windowFocusChanged(true)
        ShadowLooper.idleMainLooper()

        assertTrue(first.get().test().isFocused)
        assertTrue(first.get().keyboardRequested())

        app.getSystemService(InputMethodManager::class.java)
            .hideSoftInputFromWindow(first.get().test().windowToken, 0)
        first.leaveAndReturn()
        assertFalse("a keyboard put away stays away", first.get().keyboardRequested())

        first.pause().stop().destroy()
        val second = start()
        second.windowFocusChanged(true)
        ShadowLooper.idleMainLooper()

        assertTrue(second.get().test().isFocused)
        assertTrue(second.get().keyboardRequested())
    }

    @Test
    fun aVisitThatStartsBeforeTheKeyboardIsReadyAsksOnceItIs() {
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

    private fun HomeActivity.hintLine(): ViewGroup {
        assertTrue(HINT in words())
        return window.decorView.everyView().first { (it as? TextView)?.text?.toString() == HINT }.parent as ViewGroup
    }

    private fun ViewGroup.children() = (0 until childCount).map(::getChildAt)

    private fun View.everyView(): List<View> =
        listOf(this) + ((this as? ViewGroup)?.children()?.flatMap { it.everyView() } ?: emptyList())

    @Test
    fun theSwipeHintStaysUntilItIsClosedAndThenNeverComesBack() {
        selectThisKeyboard()
        assertTrue(HINT in open().words())
        val home = open()

        home.hintLine().children().first { it.contentDescription == "关闭" }.performClick()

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
    fun theSwipeHintSitsBetweenTheMessagesAndTheComposer() {
        selectThisKeyboard()

        val home = open()

        val hint = home.hintLine()
        assertTrue(hint.isShown)
        assertTrue(hint.height > 0)
        assertTrue(home.findViewById<View>(R.id.message_scroll).bottom <= hint.top)
        assertTrue(hint.bottom <= home.findViewById<View>(R.id.composer).top)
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
