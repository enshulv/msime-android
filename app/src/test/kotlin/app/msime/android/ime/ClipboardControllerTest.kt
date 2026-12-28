/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.app.Activity
import android.os.Looper
import android.text.TextUtils
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import app.msime.android.clipboard.ClipboardHistory
import app.msime.android.clipboard.ClipboardPanel
import app.msime.android.core.MsimeEngine
import app.msime.android.data.PhraseBook
import app.msime.android.keyboard.KeyPopup
import app.msime.android.panels.KeyboardPanel
import app.msime.android.panels.PopupLayer
import app.msime.android.privacy.DeviceLock
import app.msime.android.privacy.PrivacyGate
import app.msime.android.services.sync.scratch
import app.msime.android.testing.lockDevice
import app.msime.android.testing.permit
import app.msime.android.testing.unlockDevice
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
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN")
class ClipboardControllerTest {
    private val calls = mutableListOf<String>()
    private var keeping = true
    private var sensitive = false

    private val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
    private val history = ClipboardHistory(activity).also { it.clear() }
    private val overlay = PopupLayer(activity)
    private val popup = KeyPopup(overlay)
    private val engine = MsimeEngine().also {
        it.init("/absent/pinyin.dict", "/absent/english.dict", scratch().absolutePath)
    }

    @After
    fun closeTheEngine() = engine.close()

    private val actions = object : KeyboardPanel.Actions {
        override fun refresh() = Unit

        override fun commit(text: String) {
            calls.add("commit $text")
        }

        override fun close() {
            calls.add("close")
        }

        override fun delete() {
            calls.add("delete")
        }

        override fun space() = Unit

        override fun enter() = Unit

        override fun paste(text: String) {
            calls.add("paste $text")
        }
    }

    private val environment = object : ClipboardController.Environment {
        override val context = activity

        override fun popup() = this@ClipboardControllerTest.popup

        override fun notify(text: String) {
            calls.add("notify $text")
        }

        override fun clipboardLimit() = 50

        override fun clipboardEnabled() = keeping

        override fun turnOnClipboard() {
            keeping = true
            calls.add("turn the clipboard on")
        }

        override fun addPhrase() {
            calls.add("add phrase")
        }
    }

    private val controller = ClipboardController(environment, history, { PhraseBook(engine) }, DeviceLock(activity)) {
        permit.takeIf { !sensitive }
    }

    private val panel get() = controller.view as ClipboardPanel

    private fun open() = controller.opened(actions)

    private fun copied(vararg texts: String) = texts.forEach { history.add(permit, it) }

    private fun shown(root: View): List<View> = when {
        root.visibility != View.VISIBLE -> emptyList()
        root is ViewGroup -> listOf(root) + (0 until root.childCount).flatMap { shown(root.getChildAt(it)) }
        else -> listOf(root)
    }

    private fun labels(root: View = panel) =
        shown(root).filterIsInstance<TextView>().map { it.text.toString() }.filter { it.isNotEmpty() }

    private fun label(text: String) = shown(panel).filterIsInstance<TextView>().single { it.text.toString() == text }

    private fun described(text: String) = shown(panel).filter { it.contentDescription?.toString() == text }

    private fun tap(text: String) {
        label(text).performClick()
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun more(index: Int) = described("更多")[index].performClick()

    private fun menu() = labels(overlay)

    private fun choose(text: String) {
        shown(overlay).filterIsInstance<TextView>().single { it.text.toString() == text }.performClick()
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun phrases() = PhraseBook(engine).list("cyy")

    @Test
    fun theTopIsOneRowOfBackTwoSegmentsAndManage() {
        copied("一")
        open()
        assertEquals(listOf("返回", "管理"), described("返回").plus(described("管理")).map { "${it.contentDescription}" })
        assertEquals(listOf("剪贴板", "常用语", "管理", "一"), labels())
        assertTrue(label("剪贴板").isSelected)
        assertFalse(label("常用语").isSelected)
    }

    @Test
    fun choosingASegmentLeavesTheRoomAroundItsWords() {
        open()
        val room = (14 * activity.resources.displayMetrics.density).toInt()
        for (chosen in listOf("剪贴板", "常用语")) {
            tap(chosen)
            for (name in listOf("剪贴板", "常用语")) {
                assertEquals("$chosen $name", room to room, label(name).let { it.paddingLeft to it.paddingRight })
            }
        }
    }

    @Test
    fun thereIsNoBottomRowOfKeys() {
        copied("一")
        open()
        for (key in listOf("ABC", "删除", "空格", "回车", "清空", "收起")) assertFalse(key, key in labels())
    }

    @Test
    fun itAsksForTheToolbarRowAndStaysOutOfTheMenuList() {
        assertTrue(controller.coversTopRow)
        assertFalse(controller.listedInMenu)
    }

    @Test
    fun backReturnsToTheKeyboard() {
        open()
        described("返回").single().performClick()
        assertEquals(listOf("close"), calls)
    }

    @Test
    fun pinnedEntriesComeFirstAndSayTheyArePinned() {
        copied("旧的", "新的")
        history.setPinned("旧的", true)
        open()
        assertEquals(listOf("置顶 · 旧的", "新的"), labels().takeLast(2))
    }

    @Test
    fun aCardTakesTwoLinesAtMost() {
        copied("很长的一段\n第二行\n第三行")
        open()
        val card = label("很长的一段\n第二行\n第三行")
        assertEquals(2, card.maxLines)
        assertEquals(TextUtils.TruncateAt.END, card.ellipsize)
    }

    @Test
    fun aLockedDeviceListsNoHistoryAndNoPhrases() {
        copied("秘密")
        PhraseBook(engine).keep(permit, "常用的话")
        lockDevice()

        open()

        assertEquals(listOf("剪贴板", "常用语", "解锁后可用"), labels())
        tap("常用语")
        assertEquals(listOf("剪贴板", "常用语", "解锁后可用"), labels())
    }

    @Test
    fun aCardLeftOnScreenNeitherPastesNorOpensItsMenuOnceLocked() {
        copied("秘密")
        open()
        val card = label("秘密")

        lockDevice()
        card.performClick()
        card.performLongClick()

        assertEquals(emptyList<String>(), calls)
        assertEquals(emptyList<String>(), menu())
        assertEquals(listOf("剪贴板", "常用语", "解锁后可用"), labels())
    }

    @Test
    fun theKeyboardComingBackReplacesWhatAnOpenPanelListed() {
        copied("秘密")
        open()

        lockDevice()
        controller.followLock()

        assertFalse("秘密" in labels())
        unlockDevice()
        controller.followLock()
        assertTrue("秘密" in labels())
    }

    @Test
    fun aTappedCardIsPastedAndTheKeyboardComesBack() {
        copied("hello")
        open()
        tap("hello")
        assertEquals(listOf("paste hello", "close"), calls)
    }

    @Test
    fun moreAndHoldingACardOfferTheSameMenu() {
        copied("hello")
        open()
        more(0)
        assertEquals(listOf("置顶", "删除", "存为常用语"), menu())
        popup.dismissAll()
        label("hello").performLongClick()
        assertEquals(listOf("置顶", "删除", "存为常用语"), menu())
    }

    @Test
    fun theMenuPinsUnpinsAndDeletes() {
        copied("甲", "乙")
        open()
        more(1)
        choose("置顶")
        assertTrue(history.isPinned("甲"))
        assertEquals(listOf("置顶 · 甲", "乙"), labels().takeLast(2))
        more(0)
        choose("取消置顶")
        assertFalse(history.isPinned("甲"))
        more(0)
        choose("删除")
        assertEquals(listOf("甲"), history.entries())
    }

    @Test
    fun anEntrySavedAsAPhraseShowsOnTheOtherSegmentWithItsLines() {
        copied("第一行\n第二行")
        open()
        more(0)
        choose("存为常用语")
        assertEquals(listOf("第一行\n第二行"), phrases())
        assertEquals(listOf("notify 已存为常用语"), calls)
        assertEquals(listOf("第一行\n第二行"), history.entries())
        tap("常用语")
        assertTrue(label("常用语").isSelected)
        assertEquals("第一行\n第二行", labels().last())
    }

    @Test
    fun savingTheSamePhraseTwiceKeepsOne() {
        copied("晚安")
        open()
        repeat(2) {
            more(0)
            choose("存为常用语")
        }
        assertEquals(listOf("晚安"), phrases())
        assertEquals("notify 常用语里已经有这一条", calls.last())
    }

    @Test
    fun aPhraseThatIsTooLongIsNotSavedAndSaysSo() {
        copied("长".repeat(5000))
        open()
        more(0)
        choose("存为常用语")
        assertEquals(emptyList<String>(), phrases())
        assertEquals("notify 没有存上：内容太长或词库写不进去", calls.last())
    }

    @Test
    fun aPhraseIsPastedByATapAndCanBeDeleted() {
        PhraseBook(engine).keep(permit, "马上到")
        open()
        tap("常用语")
        more(0)
        assertEquals(listOf("删除"), menu())
        popup.dismissAll()
        tap("马上到")
        assertEquals(listOf("paste 马上到", "close"), calls)
        more(0)
        choose("删除")
        assertEquals(emptyList<String>(), phrases())
        assertTrue("还没有常用语" in labels())
    }

    @Test
    fun thePanelOpensOnTheClipboardAgain() {
        open()
        tap("常用语")
        controller.closed()
        open()
        assertTrue(label("剪贴板").isSelected)
    }

    @Test
    fun clearingAsksFirstAndKeepsThePinnedOnes() {
        copied("留", "走一", "走二")
        history.setPinned("留", true)
        open()
        tap("管理")
        assertEquals(listOf("多选删除", "清空"), menu())
        choose("清空")
        assertEquals(listOf("清空未置顶的 2 条", "取消"), menu())
        assertEquals(3, history.entries().size)
        choose("取消")
        assertEquals(3, history.entries().size)
        tap("管理")
        choose("清空")
        choose("清空未置顶的 2 条")
        assertEquals(listOf("留"), history.entries())
        assertEquals("置顶 · 留", labels().last())
    }

    @Test
    fun clearingIsNotOfferedWhenOnlyPinnedEntriesRemain() {
        copied("留")
        history.setPinned("留", true)
        open()
        tap("管理")
        assertEquals(listOf("多选删除"), menu())
    }

    @Test
    fun selectingPicksCardsWithoutPastingAndDeletesThemTogether() {
        copied("一", "二", "三")
        open()
        tap("管理")
        choose("多选删除")
        assertEquals(emptyList<View>(), described("更多"))
        tap("一")
        tap("三")
        tap("二")
        tap("二")
        assertTrue(label("一").isSelected)
        assertFalse(label("二").isSelected)
        assertTrue("已选 2 条" in labels())
        assertEquals(emptyList<String>(), calls)
        tap("删除 2")
        assertEquals(listOf("二"), history.entries())
        assertTrue("剪贴板" in labels())
    }

    @Test
    fun selectingCanBeGivenUp() {
        copied("一")
        open()
        tap("管理")
        choose("多选删除")
        tap("一")
        tap("取消")
        assertEquals(listOf("一"), history.entries())
        assertFalse(label("一").isSelected)
        tap("一")
        assertEquals(listOf("paste 一", "close"), calls)
    }

    @Test
    fun aNewCopyShowsAtOnceAndKeepsWhatIsSelected() {
        copied("一")
        open()
        tap("管理")
        choose("多选删除")
        tap("一")
        copied("二")
        controller.changed()
        assertTrue(label("一").isSelected)
        assertFalse(label("二").isSelected)
        assertTrue("已选 1 条" in labels())
    }

    @Test
    fun anEmptyHistorySaysOneSentenceAndHasNothingToManage() {
        open()
        assertEquals(listOf("剪贴板", "常用语", "复制的文字会显示在这里"), labels())
    }

    @Test
    fun withRecordingOffItSaysWhatWillBeKeptAndOpensInPlace() {
        copied("之前复制的")
        keeping = false
        open()
        assertEquals(listOf("剪贴板", "常用语", "管理", "打开后会在本机记下复制的内容", "打开"), labels())
        tap("打开")
        assertEquals(listOf("turn the clipboard on"), calls)
        assertEquals(listOf("剪贴板", "常用语", "管理", "之前复制的"), labels())
    }

    @Test
    fun aPrivateFieldOffersNoWayToOpenTheHistory() {
        keeping = false
        sensitive = true
        open()
        assertFalse("打开" in labels())
    }

    @Test
    fun aLockedDeviceOffersNeitherOpeningNorAdding() {
        keeping = false
        lockDevice()
        open()
        assertFalse("打开" in labels())
        tap("常用语")
        assertFalse("添加" in labels())
    }

    @Test
    fun aButtonLeftOnScreenDoesNothingOnceLocked() {
        keeping = false
        open()
        val button = label("打开")

        lockDevice()
        button.performClick()

        assertEquals(emptyList<String>(), calls)
    }

    @Test
    fun withNoPhrasesThePanelLeadsToAddingOne() {
        open()
        tap("常用语")
        assertEquals(listOf("剪贴板", "常用语", "还没有常用语", "添加"), labels())

        tap("添加")

        assertEquals(listOf("add phrase"), calls)
    }

    @Test
    fun thePhraseAddedMeanwhileIsListedWhenTheKeyboardComesBack() {
        open()
        tap("常用语")

        PhraseBook(engine).keep(permit, "新加的话")
        controller.inputStarted()

        assertTrue("新加的话" in labels())
    }

    @Test
    fun whatWasCopiedBeforeRecordingWentOffCanStillBeCleared() {
        copied("之前复制的", "置顶的")
        history.setPinned("置顶的", true)
        keeping = false
        open()
        tap("管理")
        assertEquals(listOf("清空"), menu())
        choose("清空")
        choose("清空未置顶的 1 条")
        assertEquals(listOf("置顶的"), history.entries())
        assertFalse("管理" in labels())
    }

    @Test
    fun aSensitiveFieldShowsNoneOfTheHistory() {
        copied("验证码 123456")
        history.setPinned("验证码 123456", true)
        sensitive = true
        open()
        assertEquals(listOf("剪贴板", "常用语", "密码框和隐私模式下不显示剪贴板"), labels())
        assertEquals(listOf("验证码 123456"), history.entries())
    }

    @Test
    fun aSensitiveFieldStillOffersSavedPhrases() {
        PhraseBook(engine).keep(permit, "马上到")
        sensitive = true
        open()
        tap("常用语")
        assertEquals("马上到", labels().last())
    }

    @Test
    fun aClosedPanelIgnoresANewCopy() {
        copied("一")
        open()
        controller.closed()
        copied("二")
        controller.changed()
        assertFalse("二" in labels())
    }

    @Test
    fun theHeaderFitsANarrowScreenAtALargeFont() {
        RuntimeEnvironment.setFontScale(1.3f)
        copied("一")
        open()
        val width = (320 * activity.resources.displayMetrics.density).toInt()
        val height = (174 * activity.resources.displayMetrics.density).toInt()
        panel.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        panel.layout(0, 0, width, height)
        val places = listOf(described("返回").single(), label("剪贴板"), label("常用语"), label("管理")).map {
            val place = android.graphics.Rect(0, 0, it.width, it.height)
            panel.offsetDescendantRectToMyCoords(it, place)
            place
        }
        val least = 44 * activity.resources.displayMetrics.density
        for (place in places) assertTrue("$places", place.width() >= least && place.height() >= least)
        for ((left, right) in places.zipWithNext()) assertTrue("$places", left.right <= right.left)
        assertTrue("$places", places.last().right <= width)
        assertTrue(label("一").height >= least)
        assertTrue(described("更多").single().width >= least)
    }

    @Test
    fun theGateOfTheServiceDecidesWhatIsSensitive() {
        val gate = PrivacyGate()
        val gated =
            ClipboardController(environment, history, { PhraseBook(engine) }, DeviceLock(activity), gate::permit)
        copied("密文")
        gate.onEditor(
            android.text.InputType.TYPE_CLASS_TEXT,
            android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        )
        gated.opened(actions)
        assertFalse("密文" in labels(gated.view))
    }
}
