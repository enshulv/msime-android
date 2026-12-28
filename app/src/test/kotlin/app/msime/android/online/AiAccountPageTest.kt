package app.msime.android.online

import android.content.DialogInterface
import android.os.Looper
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.Spinner
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import app.msime.android.credentials.CredentialVault
import app.msime.android.net.FakeServer
import app.msime.android.net.NetClient
import app.msime.android.net.NetworkGate
import app.msime.android.services.ConnectionTester
import app.msime.android.services.ai.AiFixture
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import java.util.concurrent.Executor
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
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

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "zh-rCN")
class AiAccountPageTest {
    private val f = AiFixture()
    private var status = 200
    private val server = FakeServer { exchange ->
        if (exchange.request.method == "GET") {
            exchange.respond(200, """{"data":[{"id":"m-one"},{"id":"m-two"}]}""")
        } else {
            val body = """{"choices":[{"message":{"content":"{\"candidates\":[{\"text\":\"好\"}]}"}}]}"""
            exchange.respond(status, if (status == 200) body else "bad key")
        }
    }
    private val delivered = LinkedBlockingQueue<Runnable>()
    private val client = NetClient(
        f.settings,
        NetworkGate({ _, _ -> true }, { true }, { false }),
        Executor { delivered.add(it) },
        log = {},
        credentials = CredentialVault(f.credentials)
    )
    private val asked = mutableListOf<String>()
    private var agree = true
    private val context = RuntimeEnvironment.getApplication().also {
        it.setTheme(app.msime.android.R.style.Theme_Msime)
    }

    private fun page() = AiAccountPage(context, f.providers, client, ConnectionTester(client)) {
            provider,
            accept,
            decline
        ->
        asked.add("$provider ${f.providers.endpoint(provider)}")
        if (agree) accept() else decline()
    }

    @After
    fun close() = server.close()

    private fun AiAccountPage.field(tag: String) = view.findViewWithTag<EditText>(tag)

    private fun AiAccountPage.press(tag: String) = view.findViewWithTag<Button>(tag).performClick()

    private fun AiAccountPage.message() = view.findViewWithTag<TextView>("message").text.toString()

    private fun AiAccountPage.choose(id: String) {
        val spinner = view.findViewWithTag<Spinner>("provider")
        val index = (0 until spinner.count).first { spinner.getItemAtPosition(it) == id }
        spinner.onItemSelectedListener!!.onItemSelected(spinner, null, index, 0L)
    }

    private fun answer() = requireNotNull(delivered.poll(5, TimeUnit.SECONDS)).run()

    private fun AiAccountPage.pointCustomAtTheServer() {
        choose("custom")
        field("endpoint").setText("${server.url}/v1/chat/completions")
        field("model").setText("m")
        field("token").setText("secret-7788")
        press("save")
    }

    @Test
    fun savingKeepsTheFieldsAndNeverShowsTheTokenAgain() {
        val page = page()
        page.pointCustomAtTheServer()
        assertEquals("custom", f.providers.selected())
        assertEquals("m", f.providers.model("custom"))
        assertEquals("Bearer secret-7788", f.authorization(f.providers.current()!!))
        assertEquals("", page.field("token").text.toString())
        assertTrue(page.field("token").hint.toString().contains("7788"))
        page.press("save")
        assertEquals("Bearer secret-7788", f.authorization(f.providers.current()!!))
        page.press("clear_token")
        assertFalse(f.providers.current()!!.authorized)
    }

    @Test
    fun whatIsShownForOneProviderIsNotSavedUnderAnotherChosenElsewhere() {
        val page = page()
        page.pointCustomAtTheServer()
        f.providers.select("openai")
        page.field("endpoint").setText("${server.url}/v1/other")
        page.field("model").setText("typed")
        page.press("save")
        assertEquals("https://api.openai.com/v1/chat/completions", f.providers.endpoint("openai"))
        assertEquals("gpt-4o-mini", f.providers.model("openai"))
        assertEquals("${server.url}/v1/chat/completions", f.providers.endpoint("custom"))
        assertEquals("https://api.openai.com/v1/chat/completions", page.field("endpoint").text.toString())
        assertEquals("gpt-4o-mini", page.field("model").text.toString())
    }

    @Test
    fun aProviderThatIsNotOnThePageIsNotDeleted() {
        val page = page()
        val first = page.addProvider("甲")
        val second = page.addProvider("乙")
        f.providers.select(first)
        page.press("remove")
        assertEquals(listOf(first, second), f.providers.custom().map { it.id })
        page.press("remove")
        assertEquals(listOf(second), f.providers.custom().map { it.id })
    }

    @Test
    fun comingBackShowsTheProviderChosenMeanwhile() {
        val controller = Robolectric.buildActivity(AiAccountActivity::class.java).setup()
        val activity = controller.get()
        fun field(tag: String) = activity.window.decorView.findViewWithTag<EditText>(tag)
        field("endpoint").setText("https://half.example/v1")

        controller.pause().stop()
        SettingsStore(activity).setString(SettingKeys.AiAssistantProvider.STORAGE, "openai")
        controller.restart().resume()

        assertEquals("https://api.openai.com/v1/chat/completions", field("endpoint").text.toString())
    }

    @Test
    fun aNewDestinationIsConfirmedBeforeItIsSelected() {
        agree = false
        val page = page()
        page.choose("openai")
        assertEquals(listOf("openai https://api.openai.com/v1/chat/completions"), asked)
        assertEquals("deepseek", f.providers.selected())
    }

    @Test
    fun anAddressThatIsNotHttpIsRefused() {
        val page = page()
        page.choose("custom")
        page.field("endpoint").setText("ftp://example.com")
        page.press("save")
        assertEquals("", f.providers.endpoint("custom"))
        assertTrue(page.message().isNotEmpty())
    }

    @Test
    fun theConnectionTestReportsSuccessAndTheServersRefusal() {
        val page = page()
        page.pointCustomAtTheServer()
        page.press("test")
        answer()
        assertEquals("连接成功", page.message())
        status = 401
        page.press("test")
        answer()
        assertEquals("密钥不对，或没有权限 · HTTP 401", page.message())
    }

    @Test
    fun aKeyIsNotSentAfterTheAddressMovesToAnotherOrigin() {
        val page = page()
        page.pointCustomAtTheServer()
        page.field("endpoint").setText("${server.url.replace("127.0.0.1", "localhost")}/v1/chat/completions")
        page.press("test")
        answer()
        assertEquals("地址变了，需重新填写密钥", page.message())
        assertTrue(server.requests.isEmpty())
    }

    @Test
    fun theModelListFillsAChooser() {
        val page = page()
        page.pointCustomAtTheServer()
        page.press("models")
        answer()
        val spinner = page.view.findViewWithTag<Spinner>("model_choices")
        assertEquals(listOf("m-one", "m-two"), (0 until spinner.count).map { spinner.getItemAtPosition(it) })
        spinner.onItemSelectedListener!!.onItemSelected(spinner, null, 1, 0L)
        assertEquals("m-two", page.field("model").text.toString())
    }

    @Test
    fun userProvidersCanBeAddedAndDeleted() {
        val page = page()
        page.field("new_name").setText("家里的")
        page.press("add")
        val id = f.providers.custom().single().id
        assertEquals(id, f.providers.selected())
        page.press("remove")
        assertTrue(f.providers.custom().isEmpty())
        assertEquals("deepseek", f.providers.selected())
    }

    private fun AiAccountPage.addProvider(name: String): String {
        field("new_name").setText(name)
        press("add")
        return f.providers.selected()
    }

    private fun AiAccountPage.shownNames(): List<String> {
        val spinner = view.findViewWithTag<Spinner>("provider")
        val closed = spinner.adapter.getView(spinner.selectedItemPosition, null, spinner) as TextView
        val listed = spinner.adapter as ArrayAdapter<*>
        val opened = listed.getDropDownView(spinner.selectedItemPosition, null, spinner) as TextView
        return listOf(closed.text.toString(), opened.text.toString())
    }

    private fun AiAccountPage.rename(to: String, button: Int = DialogInterface.BUTTON_POSITIVE) {
        press("rename")
        shadowOf(Looper.getMainLooper()).idle()
        val dialog = ShadowDialog.getLatestDialog() as AlertDialog
        requireNotNull(dialog.window).decorView.findViewWithTag<EditText>("renamed").setText(to)
        dialog.getButton(button).performClick()
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun aRenamedProviderKeepsItsKeyAddressAndPlace() {
        val page = page()
        val id = page.addProvider("家里的")
        page.field("endpoint").setText("${server.url}/v1/chat/completions")
        page.field("model").setText("m")
        page.field("token").setText("secret-7788")
        page.press("save")
        val address = f.providers.endpoint(id)
        page.field("model").setText("typed-and-not-saved")

        page.rename("  书房的\u0007 ")

        assertEquals("书房的", f.providers.custom().single().name)
        assertEquals(listOf("书房的", "书房的"), page.shownNames())
        assertEquals(id, f.providers.selected())
        assertEquals(address, f.providers.endpoint(id))
        assertEquals("Bearer secret-7788", f.authorization(f.providers.current()!!))
        assertEquals("typed-and-not-saved", page.field("model").text.toString())
    }

    @Test
    fun anEmptyOrOverlongNameIsRefused() {
        val page = page()
        page.addProvider("家里的")
        for (refused in listOf("", "   ", "长".repeat(81))) {
            page.rename(refused)
            assertEquals("家里的", f.providers.custom().single().name)
            assertEquals("名称不能为空，最长 80 个字", page.message())
        }
        page.rename("长".repeat(80))
        assertEquals("长".repeat(80), f.providers.custom().single().name)
    }

    @Test
    fun aNewProviderFollowsTheSameNameRule() {
        val page = page()
        page.field("new_name").setText("长".repeat(81))
        page.press("add")
        assertEquals(emptyList<String>(), f.providers.custom().map { it.name })
        assertEquals("名称不能为空，最长 80 个字", page.message())
        page.field("new_name").setText("  书房的\u0007 ")
        page.press("add")
        assertEquals(listOf("书房的"), f.providers.custom().map { it.name })
    }

    @Test
    fun cancellingARenameChangesNothing() {
        val page = page()
        page.addProvider("家里的")
        page.rename("别的", DialogInterface.BUTTON_NEGATIVE)
        assertEquals("家里的", f.providers.custom().single().name)
        assertEquals(listOf("家里的", "家里的"), page.shownNames())
    }

    @Test
    fun onlyTheUsersOwnProvidersCanBeRenamed() {
        val page = page()
        assertEquals(View.GONE, page.view.findViewWithTag<Button>("rename").visibility)
        page.addProvider("家里的")
        assertEquals(View.VISIBLE, page.view.findViewWithTag<Button>("rename").visibility)
    }
}
