package app.msime.android.home

import android.content.DialogInterface
import android.graphics.Rect
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.CompoundButton
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import app.msime.android.R
import app.msime.android.data.statistics.CharCounts
import app.msime.android.data.statistics.Increment
import app.msime.android.data.statistics.Retention
import app.msime.android.data.statistics.Snapshot
import app.msime.android.data.statistics.StatisticsStore
import app.msime.android.data.statisticsExecutor
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.testing.permit
import app.msime.android.theme.Ui
import com.google.android.material.card.MaterialCardView
import java.time.LocalDate
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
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
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN")
class StatisticsScreenTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val store by lazy { StatisticsStore(context) }
    private val settings by lazy { SettingsStore(context) }

    private fun settle() {
        repeat(2) {
            val done = CountDownLatch(1)
            statisticsExecutor.execute { done.countDown() }
            check(done.await(10, TimeUnit.SECONDS))
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    private fun open() = Robolectric.buildActivity(StatisticsActivity::class.java).setup().get().also { settle() }

    private fun views(view: View): Sequence<View> = sequence {
        if (view.visibility != View.VISIBLE) return@sequence
        yield(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) yieldAll(views(view.getChildAt(i)))
    }

    private fun StatisticsActivity.views() = views(findViewById(android.R.id.content))

    private fun StatisticsActivity.text() =
        views().filterIsInstance<TextView>().joinToString("\n") { it.text.toString() }

    private fun StatisticsActivity.click(label: String) {
        views().filterIsInstance<TextView>().first { it.text.toString() == label }.performClick()
        settle()
    }

    private fun write() {
        val today = LocalDate.now()
        val typed = Increment(today, 9, CharCounts(chinese = 81), activeMillis = 1_900)
        store.add(permit, listOf(typed), Retention.FOREVER)
    }

    private fun StatisticsActivity.switch() = views().filterIsInstance<CompoundButton>().first()

    private fun countBeforeTheUpgrade() {
        settings.raw().edit().putInt("stats_chars", 42).putInt("stats_keys", 77).commit()
    }

    private fun StatisticsActivity.edges(chart: View): List<Int> {
        val card = generateSequence(chart.parent) { it.parent }.filterIsInstance<MaterialCardView>().first()
        val spot = Rect(0, 0, chart.width, chart.height).also { it.offset(chart.scrollX, chart.scrollY) }
        card.offsetDescendantRectToMyCoords(chart, spot)
        return listOf(spot.left, card.width - spot.right, card.height - spot.bottom)
    }

    @Test
    fun theHourLabelsKeepAwayFromTheCardEdge() {
        write()
        val screen = open()
        val bars = screen.views().filterIsInstance<HourBarsView>().single()
        val room = Ui.dp(screen, 16f)
        assertTrue("${screen.edges(bars)}", screen.edges(bars).all { it >= room })
    }

    @Test
    fun theHeatCalendarSitsInsideItsCardAndLeavesNoBlankLineBelow() {
        write()
        val screen = open()
        val heat = screen.views().filterIsInstance<HeatCalendarView>().single()
        val frame = heat.parent as View
        val room = Ui.dp(screen, 16f)
        assertTrue("${screen.edges(frame)}", screen.edges(frame).all { it >= room })
        assertTrue("${screen.edges(frame)}", screen.edges(frame).last() <= room + Ui.dp(screen, 2f))
    }

    @Test
    fun theClearButtonSitsAtTheRightWithRoomBesideIt() {
        write()
        val screen = open()
        val clear = screen.views().filterIsInstance<TextView>().first { it.text.toString() == "清空统计数据" }
        val (left, right, bottom) = screen.edges(clear)
        assertEquals(Ui.dp(screen, 16f), right)
        assertTrue("$left", left > right * 2)
        assertTrue("$bottom", bottom >= Ui.dp(screen, 12f))
    }

    @Test
    fun offAndEmptyShowsOnlyTheSwitchAndTheExplanation() {
        val text = open().text()
        assertTrue(text, "只在本机记录字数、活跃时长、按键次数和选词次数，不记录输入内容，不联网。" in text)
        assertTrue(text, "累计" !in text)
        assertTrue(text, "清空统计数据" !in text)
        assertTrue(text, "旧版一直在记" !in text)
    }

    @Test
    fun turningItOnWithNothingTypedSaysSo() {
        val screen = open()
        screen.views().filterIsInstance<CompoundButton>().first().toggle()
        settle()
        assertTrue(settings.getBool(SettingKeys.StatisticsEnabled.STORAGE, false))
        assertTrue(screen.text(), "还没有统计数据" in screen.text())
    }

    @Test
    fun keyPressesPicksAndTypingTimeAreTotalledAcrossDays() {
        val today = LocalDate.now()
        store.add(
            permit,
            listOf(
                Increment(today, 9, CharCounts(chinese = 4), activeMillis = 90_000, keys = 100, selections = 7),
                Increment(
                    today.minusDays(3),
                    9,
                    CharCounts(chinese = 4),
                    activeMillis = 60_000,
                    keys = 50,
                    selections = 3
                )
            ),
            Retention.FOREVER
        )

        val text = open().text()

        assertTrue(text, "累计时长\n2.5 分钟" in text)
        assertTrue(text, "按键次数\n150 次" in text)
        assertTrue(text, "选词次数\n10 次" in text)
        assertTrue(text, "记录天数\n2 天" in text)
        assertTrue(text, "从开始记录统计起算" !in text)
    }

    @Test
    fun totalsSayTheyLeaveOutWhatWasCountedBeforeTheUpgrade() {
        settings.raw().edit().putInt("stats_chars", 42).putInt("stats_keys", 77).commit()
        write()

        val text = open().text()

        assertTrue(text, "按键次数、选词次数和累计时长从开始记录统计起算，不含升级前。" in text)
        assertTrue(text, "按键次数\n0 次" in text)
    }

    @Test
    fun recordedDataStaysVisibleWhileOff() {
        write()
        val text = open().text()
        assertTrue(text, "统计当前已关闭" in text)
        assertTrue(text, "81 字/分" in text)
        assertTrue(text, "首选命中率" in text)
        assertTrue(text, "–" in text)
    }

    @Test
    fun countsFromBeforeTheUpgradeAreShownApart() {
        settings.raw().edit().putInt("stats_chars", 42).putInt("stats_keys", 77).commit()
        val text = open().text()
        assertTrue(text, "升级前累计：字数 42 · 按键 77" in text)
        assertTrue(text, "旧版一直在记字数，升级后沿用，可在这里关闭或清空。" in text)
    }

    @Test
    fun clearingAsksOnceAndLeavesTheSwitchAlone() {
        settings.setBool(SettingKeys.StatisticsEnabled.STORAGE, true)
        write()
        val screen = open()
        screen.click("清空统计数据")
        (ShadowDialog.getLatestDialog() as AlertDialog).getButton(DialogInterface.BUTTON_NEGATIVE).performClick()
        settle()
        assertEquals(1, store.read().days.size)
        screen.click("清空统计数据")
        (ShadowDialog.getLatestDialog() as AlertDialog).getButton(DialogInterface.BUTTON_POSITIVE).performClick()
        settle()
        assertEquals(Snapshot(), store.read())
        assertTrue(settings.getBool(SettingKeys.StatisticsEnabled.STORAGE, false))
        assertTrue(screen.text(), "还没有统计数据" in screen.text())
    }

    @Test
    fun thePageStatesWhenARetentionChangeApplies() {
        write()
        val text = open().text()
        assertTrue(text, "当天已经清理过时，下一天才生效" in text)
    }

    @Test
    fun everyRetentionChoiceHasAName() {
        val names = context.resources.getStringArray(R.array.statistics_retention_names)

        assertEquals(Retention.entries.size, names.size)
    }

    @Test
    fun someoneWhoWasCountedWithoutASwitchSeesItOnAndCanTurnItOffForGood() {
        countBeforeTheUpgrade()
        val screen = open()
        assertTrue(screen.switch().isChecked)

        screen.switch().toggle()
        settle()

        assertFalse(open().switch().isChecked)
        assertEquals(42L, store.read().carriedOver?.chars)
    }

    @Test
    fun someoneWhoHadTurnedStatisticsOffStaysOffAndKeepsTheOldCounts() {
        settings.setBool(SettingKeys.StatisticsEnabled.STORAGE, false)
        countBeforeTheUpgrade()

        val screen = open()

        assertFalse(screen.switch().isChecked)
        assertTrue(screen.text(), "升级前累计：字数 42 · 按键 77" in screen.text())
    }

    @Test
    fun clearingRemovesTheCountsFromBeforeTheUpgradeForGood() {
        countBeforeTheUpgrade()
        val screen = open()

        screen.click("清空统计数据")
        (ShadowDialog.getLatestDialog() as AlertDialog).getButton(DialogInterface.BUTTON_POSITIVE).performClick()
        settle()

        assertEquals(Snapshot(), store.read())
        assertEquals(0, settings.statChars() + settings.statKeys())
        assertTrue("升级前累计" !in open().text())
    }
}
