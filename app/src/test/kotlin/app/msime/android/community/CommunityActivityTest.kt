package app.msime.android.community

import android.content.Context
import android.content.DialogInterface
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.AbsListView
import android.widget.EditText
import android.widget.ImageView
import android.widget.ListView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import app.msime.android.R
import app.msime.android.credentials.CredentialStatus
import app.msime.android.credentials.CredentialStore
import app.msime.android.credentials.CredentialVault
import app.msime.android.credentials.softwareCipher
import app.msime.android.data.openPhraseBook
import app.msime.android.data.openSeedRepository
import app.msime.android.home.SkinsActivity
import app.msime.android.net.Exchange
import app.msime.android.net.FakeServer
import app.msime.android.net.NetFeature
import app.msime.android.net.NetworkGate
import app.msime.android.services.NetworkNotices
import app.msime.android.settings.SettingsActivity
import app.msime.android.skin.Look
import app.msime.android.skin.SkinChoice
import app.msime.android.skin.SkinLibrary
import app.msime.android.skin.paint.SkinPreview
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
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
import org.robolectric.shadows.ShadowDialog

private const val SETTLE_MILLIS = 300L
private const val WAIT_STEPS = 2000
private const val WAIT_STEP_MILLIS = 10L

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN")
class CommunityActivityTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private var listStatus = 200
    private var skinPage: ((Exchange) -> String)? = null
    private val accounts = AccountServer(::serve)
    private val server = FakeServer(handler = accounts::answer)
    private val store = CredentialStore(Files.createTempDirectory("page").toFile(), softwareCipher())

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
    }

    @After
    fun close() {
        CommunityServices.replace(null)
        server.close()
    }

    private fun serve(exchange: Exchange) {
        val target = exchange.request.target
        when {
            target.endsWith("/download") -> exchange.respond(200, """{"design":{"background":255}}""")

            listStatus != 200 -> exchange.respond(listStatus, "")

            target.startsWith("/v1/community/skins") -> exchange.respond(
                200,
                skinPage?.invoke(exchange) ?: pageJson("skins", false, skinJson())
            )

            target.startsWith("/v1/community/resources?kind=dictionary") -> exchange.respond(
                200,
                pageJson("items", false, resourceJson("dictionary", wordsContent("yue'zhan" to "玥栈")))
            )

            else -> {
                val phrases = JSONObject().put("phrases", JSONArray().put(JSONObject().put("text", "晚安")))
                exchange.respond(200, pageJson("items", false, resourceJson("phrase", phrases)))
            }
        }
    }

    private fun agree() {
        val notices = NetworkNotices(context)
        notices.accept(notices.offer(NetFeature.COMMUNITY))
    }

    private fun page(): CommunityActivity =
        Robolectric.buildActivity(CommunityActivity::class.java).setup().visible().get()

    private fun views(view: View): List<View> = listOf(view) +
        (
            (view as? ViewGroup)?.let { group -> (0 until group.childCount).flatMap { views(group.getChildAt(it)) } }
                .orEmpty()
            )

    private fun all(activity: CommunityActivity) = views(activity.findViewById(android.R.id.content))

    private fun shown(activity: CommunityActivity) =
        all(activity).filter { it.isShown }.filterIsInstance<TextView>().map { it.text.toString() }

    private fun row(activity: CommunityActivity): View {
        val list = all(activity).filterIsInstance<ListView>().single()
        return list.adapter.getView(0, null, list)
    }

    private fun button(row: View) = views(row).filterIsInstance<MaterialButton>().single()

    private fun texts(view: View) = views(view).filterIsInstance<TextView>().map { it.text.toString() }

    private fun rows(activity: CommunityActivity) =
        all(activity).filterIsInstance<ListView>().single().let { it.adapter.count - it.footerViewsCount }

    private fun await(condition: () -> Boolean) {
        repeat(WAIT_STEPS) {
            shadowOf(Looper.getMainLooper()).idle()
            if (condition()) return
            Thread.sleep(WAIT_STEP_MILLIS)
        }
        assertTrue("timed out", condition())
    }

    private fun press(dialog: Int) {
        val shown = ShadowDialog.getLatestDialog() as AlertDialog
        shown.getButton(dialog).performClick()
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun beforeAgreeingNothingIsAskedOfTheServer() {
        val activity = page()
        shadowOf(Looper.getMainLooper()).idle()

        assertTrue(ShadowDialog.getLatestDialog().isShowing)
        press(DialogInterface.BUTTON_NEGATIVE)
        assertTrue("同意后才能浏览社区。" in shown(activity))
        assertEquals(0, server.connections.get())

        all(activity).filterIsInstance<MaterialButton>().first { it.text.toString() == "同意并浏览" }.performClick()
        press(DialogInterface.BUTTON_POSITIVE)
        await { rows(activity) == 1 }
    }

    @Test
    fun aSkinIsExplainedFetchedAndPutOn() {
        agree()
        val activity = page()
        await { rows(activity) == 1 }
        assertTrue("竹影" in texts(row(activity)))
        assertEquals("获取", button(row(activity)).text.toString())
        val preview = views(row(activity)).filterIsInstance<ImageView>().single()
        assertTrue(preview.drawable is SkinPreview)

        button(row(activity)).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(1, server.requests.size)
        press(DialogInterface.BUTTON_POSITIVE)
        await { button(row(activity)).text.toString() == "使用" }
        assertEquals(listOf("竹影"), SkinLibrary.of(context).list().map { it.name })

        button(row(activity)).performClick()
        for (dark in listOf(false, true)) {
            assertEquals(WORK, (SkinChoice.of(context).chosen(dark) as Look.Design).id)
        }
    }

    @Test
    fun aPhrasePackBecomesQuickPhrases() {
        agree()
        val activity = page()
        await { rows(activity) == 1 }
        all(activity).filterIsInstance<TabLayout>().single().getTabAt(1)!!.select()
        await { rows(activity) == 1 && "常用词" in texts(row(activity)) }

        button(row(activity)).performClick()
        await { button(row(activity)).text.toString() == "已添加" }
        assertEquals(setOf("晚安"), openPhraseBook(context).use { it.texts("cyy") })
    }

    @Test
    fun aDictionaryBecomesANamedSource() {
        agree()
        val activity = page()
        await { rows(activity) == 1 }
        all(activity).filterIsInstance<TabLayout>().single().getTabAt(2)!!.select()
        await { rows(activity) == 1 && "常用词" in texts(row(activity)) }

        button(row(activity)).performClick()
        await { button(row(activity)).text.toString() == "已添加" }
        assertEquals(listOf("常用词"), openSeedRepository(context).use { it.sources().map { source -> source.name } })
    }

    @Test
    fun searchAndCategoryAreAskedForOnTheSearchKeyAndTheChip() {
        agree()
        val activity = page()
        await { rows(activity) == 1 }
        val search = all(activity).filterIsInstance<EditText>().single()
        search.setText("竹")
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(1, server.requests.size)

        search.onEditorAction(EditorInfo.IME_ACTION_SEARCH)
        await { server.requests.size == 2 }
        all(activity).filterIsInstance<Chip>().first { it.text.toString() == "国风" }.performClick()
        await { server.requests.size == 3 }
        assertTrue(server.requests[2].target.endsWith("&q=%E7%AB%B9&include=category&category=guofeng"))
    }

    @Test
    fun aFailureSaysWhyAndRetries() {
        agree()
        listStatus = 429
        val activity = page()
        await { "操作较频繁，请稍后重试。" in shown(activity) }

        listStatus = 200
        all(activity).filterIsInstance<MaterialButton>().first { it.text.toString() == "重试" }.performClick()
        await { rows(activity) == 1 }
    }

    @Test
    fun theShippedServicesRefuseEveryRequestUntilTheUserAgrees() {
        CommunityServices.replace(null)
        val shipped = CommunityServices.of(context)
        val request = communityRequest(server.url, "1", "/v1/community/skins?offset=0")

        assertEquals("NEEDS_CONSENT", shipped.gate.refusal(request)?.name)
    }

    @Test
    fun withoutAgreementNeitherSearchingNorComingBackSendsAnything() {
        val controller = Robolectric.buildActivity(CommunityActivity::class.java).setup().visible()
        val activity = controller.get()
        press(DialogInterface.BUTTON_NEGATIVE)

        all(activity).filterIsInstance<EditText>().single().onEditorAction(EditorInfo.IME_ACTION_SEARCH)
        controller.pause().resume()
        shadowOf(Looper.getMainLooper()).idle()
        Thread.sleep(SETTLE_MILLIS)

        assertEquals(0, server.connections.get())
    }

    @Test
    fun theNextPageIsAskedForWhenTheEndComesNear() {
        agree()
        skinPage = { exchange ->
            val first = "offset=0&" in exchange.request.target
            pageJson("skins", first, skinJson(id = if (first) WORK else OTHER_WORK))
        }
        val activity = page()
        await { rows(activity) == 1 }
        val list = all(activity).filterIsInstance<ListView>().single()
        val scrolled = shadowOf(list as AbsListView).onScrollListener

        scrolled.onScroll(list, 0, 1, 1)

        await { rows(activity) == 2 }
        assertTrue(server.requests.elementAt(1).target, "offset=1&" in server.requests.elementAt(1).target)
    }

    @Test
    fun pagesWithNothingToShowSaySoAndCanBeAskedAgain() {
        agree()
        skinPage = { pageJson("skins", true, JSONObject()) }
        val activity = page()

        await { "暂时没有能显示的内容。" in shown(activity) }
        skinPage = null
        all(activity).filterIsInstance<MaterialButton>().first { it.text.toString() == "重试" }.performClick()

        await { rows(activity) == 1 }
    }

    @Test
    fun theCommunityCanBeStoppedAndWhatWasGottenStays() {
        agree()
        val activity = page()
        await { rows(activity) == 1 }
        button(row(activity)).performClick()
        press(DialogInterface.BUTTON_POSITIVE)
        await { button(row(activity)).text.toString() == "使用" }
        val asked = server.requests.size

        val bar = all(activity).filterIsInstance<MaterialToolbar>().single()
        bar.menu.performIdentifierAction(R.id.community_stop, 0)
        shadowOf(Looper.getMainLooper()).idle()
        press(DialogInterface.BUTTON_POSITIVE)

        val editor = store.editor()
        await { editor.status("community.anonymous_secret") !is CredentialStatus.Filled }
        assertFalse(NetworkNotices(context).agreed(NetFeature.COMMUNITY))
        assertTrue("同意后才能浏览社区。" in shown(activity))
        assertEquals(listOf("竹影"), SkinLibrary.of(context).list().map { it.name })
        assertEquals(asked, server.requests.size)
    }

    @Test
    fun theSkinPageLeadsHere() {
        val skins = Robolectric.buildActivity(SkinsActivity::class.java).setup().visible().get()
        val content: View = skins.findViewById(android.R.id.content)
        await { views(content).any { it is TextView && it.text.toString() == "皮肤社区" } }
        val title = views(content).filterIsInstance<TextView>().first { it.text.toString() == "皮肤社区" }
        generateSequence(title as View) { it.parent as? View }.first { it.hasOnClickListeners() }.performClick()
        assertEquals(CommunityActivity::class.java.name, shadowOf(skins).nextStartedActivity.component?.className)
    }

    @Test
    fun theSettingsHomeHasASkinEntryThatOpensTheSkinPage() {
        val settings = Robolectric.buildActivity(SettingsActivity::class.java).setup().visible().get()
        val content: View = settings.findViewById(android.R.id.content)
        val title = views(content).filterIsInstance<TextView>().first { it.text.toString() == "皮肤" }
        generateSequence(title as View) { it.parent as? View }.first { it.hasOnClickListeners() }.performClick()
        val intent = shadowOf(settings).nextStartedActivity
        assertEquals(SkinsActivity::class.java.name, intent?.component?.className)
    }
}
