package app.msime.android.services.update

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import app.msime.android.R
import app.msime.android.credentials.CredentialVault
import app.msime.android.net.Cancellation
import app.msime.android.net.DiagnosticNetLog
import app.msime.android.net.NetClient
import app.msime.android.net.NetworkGate
import app.msime.android.settings.SettingsStore
import app.msime.android.theme.ThemeManager
import app.msime.android.theme.Ui
import app.msime.android.theme.pageContent

class UpdateActivity : AppCompatActivity() {
    private var request: Cancellation? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.applyToActivity(this)
        super.onCreate(savedInstanceState)
        val version = packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()
        val column = pageContent(getString(R.string.check_update))
        val status = TextView(this)
        status.textSize = 16f
        status.text = getString(R.string.current_version, version)
        val check = Ui.button(this, getString(R.string.check_update), false)
        val download = Ui.button(this, getString(R.string.download), true)
        download.visibility = View.GONE
        column.addView(status)
        column.addView(check)
        column.addView(download)
        if (ReleaseCheck.isDevelopment(version)) {
            status.text = getString(R.string.development_build)
            check.isEnabled = false
            return
        }
        val log = DiagnosticNetLog.of(this)
        val client = NetClient(
            SettingsStore(this),
            NetworkGate.BUTTONS_ONLY,
            mainExecutor,
            log,
            credentials = CredentialVault.open(this)
        )
        check.setOnClickListener {
            check.isEnabled = false
            download.visibility = View.GONE
            status.text = getString(R.string.checking)
            request = client.send(ReleaseCheck.request(version)) { result ->
                check.isEnabled = true
                val outcome = ReleaseCheck.judge(version, result)
                status.text = describe(outcome)
                if (outcome is UpdateOutcome.Available) {
                    download.visibility = View.VISIBLE
                    download.setOnClickListener { open(outcome.page) }
                }
            }
        }
    }

    override fun onDestroy() {
        request?.cancel()
        super.onDestroy()
    }

    private fun describe(outcome: UpdateOutcome): String = when (outcome) {
        is UpdateOutcome.Available -> getString(R.string.update_available, outcome.version)
        UpdateOutcome.Current -> getString(R.string.up_to_date)
        UpdateOutcome.NoRelease -> getString(R.string.no_release)
        UpdateOutcome.RateLimited -> getString(R.string.rate_limited)
        UpdateOutcome.Failed -> getString(R.string.check_failed)
    }

    private fun open(page: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(page)))
        } catch (e: ActivityNotFoundException) {
            val clipboard = getSystemService(ClipboardManager::class.java)
            clipboard.setPrimaryClip(ClipData.newPlainText(getString(R.string.download), page))
            Toast.makeText(this, R.string.link_copied, Toast.LENGTH_SHORT).show()
        }
    }
}
