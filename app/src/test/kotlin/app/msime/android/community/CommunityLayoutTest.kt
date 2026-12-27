/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.community

import android.content.Context
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ListView
import android.widget.TextView
import app.msime.android.credentials.CredentialStore
import app.msime.android.credentials.CredentialVault
import app.msime.android.credentials.softwareCipher
import app.msime.android.net.Exchange
import app.msime.android.net.FakeServer
import app.msime.android.net.NetFeature
import app.msime.android.net.NetworkGate
import app.msime.android.services.NetworkNotices
import com.google.android.material.button.MaterialButton
import com.google.android.material.tabs.TabLayout
import java.nio.file.Files
import org.json.JSONArray
import org.json.JSONObject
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

private const val WAIT_STEPS = 2000
private const val WAIT_STEP_MILLIS = 10L
private const val LARGE_FONT = 1.3f
private const val TOUCH_DP = 48
private const val SERVER_WORDS = "社区暂时不可用，请稍后重试。"

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w360dp-h740dp-xhdpi")
class CommunityLayoutTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private var skins: (Exchange) -> Unit = { it.respond(200, pageJson("skins", false, skinJson())) }
    private val server = FakeServer(handler = ::serve)
    private val store = CredentialStore(Files.createTempDirectory("layout").toFile(), softwareCipher())

    init {
        CommunityServices.replace(
            CommunityServices(
                context,
                server.url,
                NetworkGate({ _, _ -> true }, { true }, { false }),
                store.editor(),
                CredentialVault(store)
            )
        )
        val notices = NetworkNotices(context)
        notices.accept(notices.offer(NetFeature.COMMUNITY))
    }

    @After
    fun close() {
        CommunityServices.replace(null)
        server.close()
    }

    private fun serve(exchange: Exchange) {
        if (exchange.request.target.startsWith("/v1/community/skins")) return skins(exchange)
        val phrases = JSONObject().put("phrases", JSONArray().put(JSONObject().put("text", "长".repeat(1990))))
        val item = resourceJson("phrase", phrases)
            .put("name", "很长的名字".repeat(6))
            .put("description", "很长的说明".repeat(56))
            .put("author", "很长的作者名".repeat(8))
        exchange.respond(200, pageJson("items", false, item))
    }

    private fun page(): CommunityActivity =
        Robolectric.buildActivity(CommunityActivity::class.java).setup().visible().get()

    private fun views(view: View): List<View> = listOf(view) +
        (view as? ViewGroup)?.let { group -> (0 until group.childCount).flatMap { views(group.getChildAt(it)) } }
            .orEmpty()

    private fun all(activity: CommunityActivity) = views(activity.window.decorView)

    private fun text(activity: CommunityActivity, words: String) =
        all(activity).filterIsInstance<TextView>().firstOrNull { it.isShown && it.text.toString() == words }

    private fun list(activity: CommunityActivity) = all(activity).filterIsInstance<ListView>().single()

    private fun rows(activity: CommunityActivity) = list(activity).let { it.adapter.count - it.footerViewsCount }

    private fun await(condition: () -> Boolean) {
        repeat(WAIT_STEPS) {
            shadowOf(Looper.getMainLooper()).idle()
            if (condition()) return
            Thread.sleep(WAIT_STEP_MILLIS)
        }
        assertTrue("timed out", condition())
    }

    private fun top(view: View) = IntArray(2).also(view::getLocationInWindow)[1]

    private fun insideTheList(view: View) = generateSequence(view.parent) { it.parent }.any { it is ListView }

    @Test
    fun aFailureWithNothingListedSitsUnderTheFiltersWithRetryRightBelow() {
        skins = { it.respond(503, "") }
        val activity = page()
        await { text(activity, SERVER_WORDS) != null }

        val words = text(activity, SERVER_WORDS)!!
        val retry = text(activity, "重试")!!
        val chips = all(activity).filterIsInstance<HorizontalScrollView>().last { it.isShown }
        assertTrue(top(words) >= top(chips) + chips.height)
        assertTrue("near the filters", top(words) - (top(chips) + chips.height) < words.height * 2)
        assertTrue(top(retry) >= top(words) + words.height)
        assertTrue(top(retry) - (top(words) + words.height) < retry.height)
        assertFalse(insideTheList(words))
    }

    @Test
    fun aLaterPageThatFailsSaysSoAtTheEndOfTheList() {
        skins = { exchange ->
            if ("offset=0&" in exchange.request.target) {
                exchange.respond(200, pageJson("skins", true, skinJson()))
            } else {
                exchange.respond(503, "")
            }
        }
        val activity = page()
        await { rows(activity) == 1 }
        shadowOf(list(activity) as android.widget.AbsListView).onScrollListener.onScroll(list(activity), 0, 1, 2)
        await { text(activity, SERVER_WORDS) != null }

        assertTrue(insideTheList(text(activity, SERVER_WORDS)!!))
        assertTrue(insideTheList(text(activity, "重试")!!))
    }

    @Test
    fun theFiltersSlideWithoutAScrollBarAndRunToTheEdge() {
        val activity = page()
        await { rows(activity) == 1 }

        val chips = all(activity).filterIsInstance<HorizontalScrollView>().last { it.isShown }
        assertFalse(chips.isHorizontalScrollBarEnabled)
        assertFalse(chips.clipToPadding)
    }

    @Test
    fun comingInDoesNotPutTheCursorInTheSearchBox() {
        val activity = page()
        await { rows(activity) == 1 }

        assertFalse(activity.window.decorView.findFocus() is EditText)
        assertTrue(all(activity).filterIsInstance<EditText>().single().isFocusableInTouchMode)
    }

    @Test
    fun everyCardButtonSaysWhatItDoesToWhich() {
        val activity = page()
        await { rows(activity) == 1 }

        val row = list(activity).adapter.getView(0, null, list(activity))

        assertEquals("获取 竹影", views(row).filterIsInstance<MaterialButton>().single().contentDescription)
    }

    @Test
    fun largeTypeAndLongWordsLeaveTheButtonWhole() {
        RuntimeEnvironment.setFontScale(LARGE_FONT)
        val activity = page()
        await { rows(activity) == 1 }
        all(activity).filterIsInstance<TabLayout>().single().getTabAt(1)!!.select()
        await { text(activity, "很长的名字".repeat(6)) != null }

        val row = list(activity).getChildAt(0)
        val button = views(row).filterIsInstance<MaterialButton>().single()
        val touch = TOUCH_DP * context.resources.displayMetrics.density
        val left = IntArray(2).also(button::getLocationInWindow)[0]

        assertEquals(1, button.lineCount)
        assertTrue(button.width >= touch && button.height >= touch)
        assertTrue(left + button.width <= row.width)
    }
}
