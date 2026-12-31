/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.graphics.Canvas
import android.graphics.Rect
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeProvider
import android.widget.TextView
import app.msime.android.R
import app.msime.android.keyboard.ExpandedCandidateView
import app.msime.android.keyboard.KeyAction
import app.msime.android.keyboard.ReadingColumn
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.AudioDeviceInfoBuilder

private const val ID_SEARCH_LIMIT = 20_000

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h800dp-mdpi")
class ScreenReaderServiceTest {
    @Before
    fun theFunctionRowHasSeparateSymbolAndNumberKeys() {
        settingsPreferences().edit().putString(SettingKeys.AndroidSymbolNumberKeys.STORAGE, "separate").commit()
    }

    private class Spoken(val view: View) {
        val provider: AccessibilityNodeProvider = checkNotNull(view.accessibilityNodeProvider) { "no nodes" }

        val ids: List<Int>
            get() {
                val host = provider.createAccessibilityNodeInfo(AccessibilityNodeProvider.HOST_VIEW_ID)!!
                return generateSequence(0) { it + 1 }.take(ID_SEARCH_LIMIT)
                    .filter { provider.createAccessibilityNodeInfo(it) != null }
                    .take(host.childCount)
                    .toList()
            }

        fun node(id: Int): AccessibilityNodeInfo = provider.createAccessibilityNodeInfo(id)!!

        fun name(id: Int): String = node(id).contentDescription.toString()

        val names: List<String> get() = ids.map(::name)

        fun id(name: String): Int = ids.firstOrNull { name(it) == name } ?: error("$name not in $names")

        fun turnForward() = provider.performAction(
            AccessibilityNodeProvider.HOST_VIEW_ID,
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD,
            null
        )

        fun doubleTap(id: Int) = provider.performAction(id, AccessibilityNodeInfo.ACTION_CLICK, null)

        fun click(name: String) = provider.performAction(id(name), AccessibilityNodeInfo.ACTION_CLICK, null)
    }

    private fun drawn(view: View): Spoken {
        view.measure(
            View.MeasureSpec.makeMeasureSpec(411, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(300, View.MeasureSpec.AT_MOST)
        )
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
        view.draw(Canvas())
        return Spoken(view)
    }

    private fun english(inputType: Int = InputType.TYPE_CLASS_TEXT) =
        ServiceHarness(inputType).also { it.press(KeyAction.Language) }

    private fun password() = ServiceHarness(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)

    private fun settle() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))

    @Test
    fun everyKeyIsANodeNamedByItsFaceOrItsChineseName() {
        val names = drawn(english().keyboardView).names
        assertEquals(35, names.size)
        for (name in listOf("q", "m", ",", ".", "上档", "删除", "回车", "符号与数字")) {
            assertTrue("$name in $names", name in names)
        }
        assertTrue(names.toString(), names.any { it.startsWith("空格") })
        assertTrue(names.toString(), names.any { it.startsWith("切换中英文") })
    }

    @Test
    fun aDoubleTapTypesTheKey() {
        val keyboard = english()
        assertTrue(drawn(keyboard.keyboardView).click(","))
        settle()
        assertEquals(listOf(","), keyboard.committed)
    }

    @Test
    fun theLongPressChoicesAreActionsOnTheKey() {
        val keyboard = english()
        val spoken = drawn(keyboard.keyboardView)
        val id = spoken.id("q")
        val action = spoken.node(id).actionList.first { it.label == "1" }
        assertTrue(spoken.provider.performAction(id, action.id, null))
        settle()
        assertEquals(listOf("1"), keyboard.committed)
    }

    @Test
    fun aNodeCoversTheKeyAFingerWouldHit() {
        val keyboard = english()
        val spoken = drawn(keyboard.keyboardView)

        @Suppress("DEPRECATION")
        val bounds = Rect().also { spoken.node(spoken.id(",")).getBoundsInParent(it) }
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(0, 0, action, bounds.exactCenterX(), bounds.exactCenterY(), 0)
            keyboard.keyboardView.onTouchEvent(event)
            event.recycle()
        }
        settle()
        assertEquals(listOf(","), keyboard.committed)
    }

    @Test
    fun exploringByTouchTakesTheHoverEvents() {
        val keyboard = english()
        val spoken = drawn(keyboard.keyboardView)
        val manager = RuntimeEnvironment.getApplication().getSystemService(AccessibilityManager::class.java)
        shadowOf(manager).setTouchExplorationEnabled(true)
        shadowOf(manager).setEnabled(true)
        val event = MotionEvent.obtain(0, 0, MotionEvent.ACTION_HOVER_ENTER, 20f, 20f, 0)
        event.source = InputDevice.SOURCE_TOUCHSCREEN
        assertTrue(spoken.view.dispatchGenericMotionEvent(event))
        event.recycle()
    }

    @Test
    fun aPasswordFieldDoesNotReadTheKeys() {
        val names = drawn(password().keyboardView).names
        assertTrue(names.toString(), "q" !in names && names.count { it == "圆点" } >= 26)
        assertTrue(names.toString(), "删除" in names)
    }

    @Test
    fun aPasswordFieldReadsTheKeysWhenTheSystemAllowsIt() {
        @Suppress("DEPRECATION")
        Settings.Secure.putInt(
            RuntimeEnvironment.getApplication().contentResolver,
            Settings.Secure.ACCESSIBILITY_SPEAK_PASSWORD,
            1
        )
        val names = drawn(password().keyboardView).names
        assertTrue(names.toString(), "q" in names && "圆点" !in names)
    }

    @Test
    fun candidatesCanBeReadAndChosen() {
        val keyboard = ServiceHarness()
        keyboard.type("ni")
        settle()
        val spoken = drawn(keyboard.candidateStrip)
        val first = keyboard.candidateStrip.candidates.first().label
        assertTrue(spoken.names.toString(), spoken.names.first().startsWith(first))
        assertTrue(spoken.names.toString(), "展开候选" in spoken.names)
        assertTrue(spoken.node(spoken.ids.first()).isSelected)
        assertTrue(spoken.click(spoken.names.first()))
        settle()
        assertEquals(listOf(first), keyboard.committed)
    }

    @Test
    fun theExpandedCandidatesCanBeReadAndChosen() {
        val keyboard = ServiceHarness()
        keyboard.type("ni")
        settle()
        val strip = drawn(keyboard.candidateStrip)
        assertTrue(strip.click("展开候选"))
        settle()
        val view = keyboard.rootView.findViewById<ExpandedCandidateView>(R.id.expanded_container)
        assertNotNull(view)
        val expanded = drawn(view)
        assertTrue(expanded.names.toString(), "收起候选" in expanded.names && "下一页" in expanded.names)
        val word = view.visibleCandidates()[1].label
        assertTrue(expanded.click(expanded.names.first { it.startsWith(word) }))
        settle()
        assertEquals(listOf(word), keyboard.committed)
    }

    private val app get() = RuntimeEnvironment.getApplication()

    private val accessibility get() = app.getSystemService(AccessibilityManager::class.java)

    private fun screenReaderOn(exploring: Boolean = true) {
        shadowOf(accessibility).setEnabled(true)
        shadowOf(accessibility).setTouchExplorationEnabled(exploring)
    }

    private fun sentBy(view: View): List<AccessibilityEvent> {
        val sent = mutableListOf<AccessibilityEvent>()
        (view.parent as View).accessibilityDelegate = object : View.AccessibilityDelegate() {
            override fun onRequestSendAccessibilityEvent(
                host: ViewGroup,
                child: View,
                event: AccessibilityEvent
            ): Boolean {
                sent.add(event)
                return false
            }
        }
        return sent
    }

    private fun hover(view: View, x: Float, y: Float): Boolean {
        val event = MotionEvent.obtain(0, 0, MotionEvent.ACTION_HOVER_ENTER, x, y, 0)
        event.source = InputDevice.SOURCE_TOUCHSCREEN
        return view.dispatchGenericMotionEvent(event).also { event.recycle() }
    }

    private fun ServiceHarness.assertNothingElseIsTyped(heard: String, act: () -> Unit) {
        val before = committed.size
        val composed = engine.raw()
        act()
        settle()
        val typed = committed.drop(before)
        assertTrue("heard $heard, typed $typed", typed.isEmpty() || typed == listOf(heard))
        val spelled = engine.raw()
        if (typed.isEmpty()) {
            assertTrue("heard $heard, spelled $spelled", spelled == composed || spelled == composed + heard)
        }
    }

    private fun composingStrip(letters: String = "ni"): Pair<ServiceHarness, Spoken> {
        val keyboard = ServiceHarness()
        keyboard.type(letters)
        settle()
        return keyboard to drawn(keyboard.candidateStrip)
    }

    private fun Spoken.words(keyboard: ServiceHarness): List<Int> {
        val shown = keyboard.candidateStrip.visibleCandidates().map { it.label }
        return ids.filter { id -> shown.any { name(id).startsWith(it) } }
    }

    @Test
    fun aWordHeardBeforeThePageTurnedIsNotReplaced() {
        val (keyboard, spoken) = composingStrip()
        val id = spoken.words(keyboard)[1]
        val heard = spoken.name(id)
        spoken.turnForward()
        drawn(spoken.view)
        keyboard.assertNothingElseIsTyped(heard) { spoken.doubleTap(id) }
    }

    @Test
    fun theNextPageButtonKeepsTurningThePage() {
        val (keyboard, spoken) = composingStrip()
        spoken.turnForward()
        drawn(spoken.view)
        val second = keyboard.candidateStrip.visibleCandidates().map { it.label }
        assertTrue(spoken.turnForward())
        drawn(spoken.view)
        assertNotEquals(second, keyboard.candidateStrip.visibleCandidates().map { it.label })
        assertEquals(emptyList<String>(), keyboard.committed)
    }

    @Test
    fun aWordHeardBeforeAnotherWasChosenIsNotReplaced() {
        val (keyboard, spoken) = composingStrip("nihaoma")
        val partial = spoken.words(keyboard).first { spoken.name(it).startsWith("你，") || spoken.name(it) == "你" }
        val other = spoken.words(keyboard)[1]
        val heard = spoken.name(other)
        spoken.doubleTap(partial)
        settle()
        drawn(spoken.view)
        keyboard.assertNothingElseIsTyped(heard.substringBefore("，")) { spoken.doubleTap(other) }
    }

    @Test
    fun aCloudWordArrivingLateDoesNotTakeTheHeardPlace() {
        val (keyboard, spoken) = composingStrip()
        val id = spoken.words(keyboard)[1]
        val heard = spoken.name(id).substringBefore("，")
        val engine = keyboard.engine
        assertTrue(engine.submitCandidate(engine.compositionVersion(), "cloud", "云来词", "", 0))
        keyboard.refreshView()
        keyboard.assertNothingElseIsTyped(heard) { spoken.doubleTap(id) }
        assertTrue("云来词" !in keyboard.committed)
    }

    @Test
    fun aLateCloudWordLeavesTheHeardWordPressable() {
        val (keyboard, spoken) = composingStrip()
        val id = spoken.words(keyboard)[1]
        val heard = spoken.name(id).substringBefore("，")
        val engine = keyboard.engine
        assertTrue(engine.submitCandidate(engine.compositionVersion(), "cloud", "云来词", "", 0))
        keyboard.refreshView()
        drawn(spoken.view)
        assertTrue(spoken.doubleTap(id))
        settle()
        assertEquals(listOf(heard), keyboard.committed)
    }

    private fun assertTheKeyIsGoneWithItsFace(keyboard: ServiceHarness, name: String, change: () -> Unit) {
        val spoken = drawn(keyboard.keyboardView)
        val id = spoken.id(name)
        change()
        settle()
        drawn(keyboard.keyboardView)
        keyboard.assertNothingElseIsTyped(name) { spoken.doubleTap(id) }
    }

    @Test
    fun theLanguageKeyHeardBeforeTheSwitchDoesNothingUnheard() {
        val keyboard = english()
        val name = drawn(keyboard.keyboardView).names.first { it.startsWith("切换中英文") }
        assertTheKeyIsGoneWithItsFace(keyboard, name) { keyboard.press(KeyAction.Language) }
    }

    @Test
    fun theSymbolKeyHeardBeforeTheNumberKeyboardTypesNothingElse() {
        val keyboard = english()
        assertTheKeyIsGoneWithItsFace(keyboard, "符号与数字") { keyboard.press(KeyAction.Symbols) }
    }

    @Test
    fun theLettersKeyOfTheNumberPadDoesNotTurnIntoALetter() {
        val keyboard = ServiceHarness(InputType.TYPE_CLASS_NUMBER)
        assertTheKeyIsGoneWithItsFace(keyboard, "字母") { keyboard.press(KeyAction.ModeLetters) }
    }

    @Test
    fun anIdFromBeforeTheScreenTurnedMeansNothingAfterwards() {
        val keyboard = english()
        val old = drawn(keyboard.keyboardView)
        val id = old.id("q")
        RuntimeEnvironment.setQualifiers("+land")
        keyboard.service.onConfigurationChanged(keyboard.service.resources.configuration)
        settle()
        val turned = drawn(keyboard.keyboardView)
        if (turned.view !== old.view) assertNull(turned.provider.createAccessibilityNodeInfo(id))
        keyboard.assertNothingElseIsTyped("q") { turned.doubleTap(id) }
    }

    @Test
    fun theShiftedMarksAreReadAsTheyType() {
        val keyboard = english()
        keyboard.press(KeyAction.Shift)
        val spoken = drawn(keyboard.keyboardView)
        val id = spoken.ids.first { spoken.name(it) == "," || spoken.name(it) == "，" }
        val heard = spoken.name(id)
        spoken.doubleTap(id)
        settle()
        assertEquals(listOf(heard), keyboard.committed)
    }

    @Test
    fun theReaderIsToldWhenTheContentChangesAndItsFocusIsLetGo() {
        screenReaderOn()
        val (keyboard, spoken) = composingStrip()
        val id = spoken.words(keyboard)[1]
        spoken.provider.performAction(id, AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null)
        val sent = sentBy(spoken.view)
        spoken.turnForward()
        drawn(spoken.view)
        val types = sent.map { it.eventType }
        assertTrue(types.toString(), AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED in types)
        assertTrue(types.toString(), AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUS_CLEARED in types)
    }

    @Test
    fun exploringByTouchSpeaksTheKeyUnderTheFinger() {
        screenReaderOn()
        val keyboard = english()
        val spoken = drawn(keyboard.keyboardView)

        @Suppress("DEPRECATION")
        val bounds = Rect().also { spoken.node(spoken.id("q")).getBoundsInParent(it) }
        val sent = sentBy(spoken.view)
        assertTrue(hover(spoken.view, bounds.exactCenterX(), bounds.exactCenterY()))
        val entered = sent.single { it.eventType == AccessibilityEvent.TYPE_VIEW_HOVER_ENTER }
        assertEquals("q", entered.contentDescription.toString())
    }

    @Test
    fun hoverIsLeftAloneWithoutTouchExploration() {
        screenReaderOn(exploring = false)
        val spoken = drawn(english().keyboardView)
        val sent = sentBy(spoken.view)
        hover(spoken.view, 20f, 20f)
        assertTrue(sent.none { it.eventType == AccessibilityEvent.TYPE_VIEW_HOVER_ENTER })
    }

    private fun chinesePassword(): ServiceHarness = password().also { it.press(KeyAction.Language) }

    @Test
    fun aPasswordFieldDoesNotHandOverWhatIsBeingSpelled() {
        val keyboard = chinesePassword()
        keyboard.type("nihao")
        settle()
        val strip = drawn(keyboard.candidateStrip)
        val secrets = keyboard.candidateStrip.visibleCandidates().map { it.label }
        assertTrue(secrets.isNotEmpty())
        assertTrue(strip.names.toString(), strip.names.none { name -> secrets.any { name.startsWith(it) } })
        val chip = keyboard.preeditChip.createAccessibilityNodeInfo()!!
        for (handed in listOf(chip.contentDescription, keyboard.preeditChip.contentDescription)) {
            assertTrue("$handed", "ni" !in handed?.toString().orEmpty())
        }
        assertTrue(strip.click("展开候选"))
        settle()
        val expanded = drawn(keyboard.expandedView)
        assertTrue(expanded.names.toString(), expanded.names.none { name -> secrets.any { name.startsWith(it) } })
    }

    @Test
    fun aPasswordFieldOffersNoLongPressNamesAndKeepsSpaceQuiet() {
        val keyboard = password()
        val spoken = drawn(keyboard.keyboardView)
        assertTrue(spoken.names.toString(), spoken.names.none { it.startsWith("空格") })
        val labels = spoken.ids.flatMap { id -> spoken.node(id).actionList.mapNotNull { it.label?.toString() } }
        assertEquals(listOf("清空"), labels)
    }

    @Test
    fun aNumberPasswordDoesNotReadTheDigits() {
        val keyboard = ServiceHarness(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD)
        val names = drawn(keyboard.keyboardView).names
        assertTrue(names.toString(), names.none { it.any(Char::isDigit) } && names.count { it == "圆点" } >= 10)
    }

    private fun passwordNamesWithOutput(type: Int): List<String> {
        val device = AudioDeviceInfoBuilder.newBuilder().setType(type).build()
        shadowOf(app.getSystemService(AudioManager::class.java)).setOutputDevices(listOf(device))
        return drawn(password().keyboardView).names
    }

    @Test
    fun aBluetoothSpeakerDoesNotUnlockThePasswordKeys() {
        val names = passwordNamesWithOutput(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)
        assertTrue(names.toString(), "q" !in names)
    }

    @Test
    fun aWiredHeadsetUnlocksThePasswordKeys() {
        val names = passwordNamesWithOutput(AudioDeviceInfo.TYPE_WIRED_HEADSET)
        assertTrue(names.toString(), "q" in names)
    }

    @Test
    fun aLowEnergyHeadsetTypeDoesNotUnlockThePasswordKeys() {
        val names = passwordNamesWithOutput(AudioDeviceInfo.TYPE_BLE_HEADSET)
        assertTrue(names.toString(), "q" !in names)
    }

    @Test
    fun thePreeditStopsBeingReadOnceTheHeadsetIsUnplugged() {
        val audio = shadowOf(app.getSystemService(AudioManager::class.java))
        val headset = AudioDeviceInfoBuilder.newBuilder().setType(AudioDeviceInfo.TYPE_WIRED_HEADSET).build()
        audio.setOutputDevices(listOf(headset))
        val keyboard = chinesePassword()
        keyboard.type("nihao")
        settle()
        audio.setOutputDevices(emptyList())

        @Suppress("DEPRECATION")
        val touched = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_VIEW_HOVER_ENTER)
        keyboard.preeditChip.onInitializeAccessibilityEvent(touched)
        for (handed in listOf(touched.contentDescription, keyboard.preeditChip.contentDescription)) {
            assertTrue("$handed", "ni" !in handed?.toString().orEmpty())
        }
    }

    @Test
    fun aStripWithOnlyTheSpellingDoesNotReadItInAPasswordField() {
        val keyboard = chinesePassword()
        keyboard.candidateStrip.setCandidates("nihao", emptyList())
        val names = drawn(keyboard.candidateStrip).names
        assertTrue(names.toString(), "圆点" in names && names.none { "ni" in it })
    }

    private fun chinesePasswordOn(keyboardType: Int): ServiceHarness {
        settingsPreferences().edit().putInt(SettingKeys.AndroidKeyboardType.STORAGE, keyboardType).commit()
        return chinesePassword()
    }

    @Test
    fun aNineKeyPasswordDoesNotReadTheReadingColumn() {
        val keyboard = chinesePasswordOn(SettingsStore.KEYBOARD_9)
        "64".forEach { keyboard.press(KeyAction.Digit(it)) }
        settle()
        val column = keyboard.rootView.findViewById<ReadingColumn>(R.id.reading_column).getChildAt(0) as ViewGroup
        val items = (0 until column.childCount).map { column.getChildAt(it) as TextView }
        assertTrue(items.any { it.text.toString() == "ni" })
        for (item in items) {
            val node = item.createAccessibilityNodeInfo()!!
            assertEquals("圆点", node.text.toString())
            assertEquals("圆点", node.contentDescription.toString())
        }
    }

    @Test
    fun aFourteenKeyPasswordDoesNotNameTheSyllableSeparator() {
        val keyboard = chinesePasswordOn(SettingsStore.KEYBOARD_14)
        keyboard.press(KeyAction.Group("qw"))
        settle()
        val names = drawn(keyboard.keyboardView).names
        assertTrue(names.toString(), "分词" !in names && "圆点" in names)
    }

    @Test
    fun theShiftKeyOfAPasswordFieldDoesNotNameTheSyllableSeparator() {
        val keyboard = chinesePassword()
        keyboard.type("ni")
        settle()
        val names = drawn(keyboard.keyboardView).names
        assertTrue(names.toString(), "分词" !in names && "圆点" in names)
    }
}
