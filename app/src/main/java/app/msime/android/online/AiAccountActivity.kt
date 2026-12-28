package app.msime.android.online

import android.os.Bundle
import android.widget.LinearLayout
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import app.msime.android.R
import app.msime.android.credentials.CredentialEditor
import app.msime.android.credentials.CredentialVault
import app.msime.android.net.DiagnosticNetLog
import app.msime.android.net.NetClient
import app.msime.android.net.NetFeature
import app.msime.android.net.NetworkGate
import app.msime.android.services.ConnectionTester
import app.msime.android.services.NetworkNotices
import app.msime.android.services.Offer
import app.msime.android.services.ai.AiProviders
import app.msime.android.settings.SettingsStore
import app.msime.android.theme.ThemeManager
import app.msime.android.theme.Ui
import app.msime.android.theme.pageContent

class AiAccountActivity : AppCompatActivity() {
    private lateinit var client: NetClient
    private lateinit var page: AiAccountPage

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager.applyToActivity(this)
        val settings = SettingsStore(this)
        client = NetClient(
            settings,
            NetworkGate.TESTS_ONLY,
            mainExecutor,
            DiagnosticNetLog.of(this),
            credentials = CredentialVault.open(this)
        )
        val notices = NetworkNotices(this)
        val waiting = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val providers = AiProviders(settings, CredentialEditor.open(this))
        val choose = Confirmation { provider, accept, decline ->
            ask(notices.offerAi(provider), decline) { offer ->
                accept()
                record(offer, notices, waiting)
            }
        }
        val tester = ConnectionTester(this)
        page = AiAccountPage(this, providers, client, tester, { show(waiting, notices) }, choose)
        val content = pageContent(getString(R.string.ai_account_title))
        content.addView(waiting)
        show(waiting, notices)
        content.addView(page.view)
    }

    override fun onResume() {
        super.onResume()
        page.refresh()
    }

    private fun show(waiting: LinearLayout, notices: NetworkNotices) {
        waiting.removeAllViews()
        if (!notices.pending(NetFeature.AI)) return
        val title = getString(R.string.consent_ai)
        val needed = getString(R.string.consent_needed)
        waiting.addView(
            Ui.row(this, 0, title, needed, Ui.chevron(this)) {
                ask(notices.offer(NetFeature.AI), {}) { record(it, notices, waiting) }
            }
        )
    }

    private fun record(offer: Offer, notices: NetworkNotices, waiting: LinearLayout) {
        if (!notices.accept(offer)) {
            ask(notices.offer(NetFeature.AI), {}) { record(it, notices, waiting) }
        }
        show(waiting, notices)
    }

    private fun ask(offer: Offer, declined: () -> Unit, agreed: (Offer) -> Unit) {
        val hosts = offer.hosts.joinToString("\n")
        val route = offer.proxy?.let { "\n" + getString(R.string.consent_via_proxy, it) }.orEmpty()
        val message = getString(R.string.consent_sends_ai) + "\n\n" +
            getString(R.string.consent_destinations, hosts) + route
        AlertDialog.Builder(this)
            .setMessage(message)
            .setPositiveButton(android.R.string.ok) { _, _ -> agreed(offer) }
            .setNegativeButton(android.R.string.cancel) { dialog, _ -> dialog.cancel() }
            .setOnCancelListener { declined() }
            .show()
    }

    override fun onDestroy() {
        client.cancelAll()
        super.onDestroy()
    }
}
