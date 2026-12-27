package app.msime.android.online

import android.widget.Button
import android.widget.EditText
import android.widget.Spinner
import android.widget.TextView
import app.msime.android.credentials.CredentialVault
import app.msime.android.net.FakeServer
import app.msime.android.net.NetClient
import app.msime.android.net.NetworkGate
import app.msime.android.services.ConnectionTester
import app.msime.android.services.ai.AiFixture
import java.util.concurrent.Executor
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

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
}
