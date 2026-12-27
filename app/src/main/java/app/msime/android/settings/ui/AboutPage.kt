package app.msime.android.settings.ui

import android.content.Context
import android.os.Build
import android.widget.LinearLayout
import app.msime.android.R
import app.msime.android.settings.LocalizedCatalog
import app.msime.android.settings.SettingControl
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.theme.Ui

class AboutPage(private val context: Context, private val openDocument: (String) -> Unit) {
    private val info = context.packageManager.getPackageInfo(context.packageName, 0)
    private val version = "${info.versionName} (${info.longVersionCode})"

    fun helpSection(card: LinearLayout) {
        link(card, R.string.quick_start, null) { openDocument(DocumentPage.HELP) }
        link(card, R.string.faq, null) { openDocument(DocumentPage.FAQ) }
        link(card, R.string.manual, MANUAL) { Links.open(context, MANUAL) }
    }

    fun feedbackSection(card: LinearLayout) {
        link(card, R.string.issues, ISSUES) { Links.open(context, ISSUES) }
        link(card, R.string.qq_group, QQ_GROUP) { Links.copy(context, QQ_GROUP) }
        link(card, R.string.telegram, TELEGRAM) { Links.open(context, TELEGRAM) }
        link(card, R.string.copy_diagnostics, context.getString(R.string.report_advice)) {
            Links.copy(context, diagnostics())
        }
    }

    fun aboutSection(card: LinearLayout) {
        val row = Ui.row(context, 0, context.getString(R.string.version), version, null, null)
        row.setOnLongClickListener {
            Links.copy(context, version)
            true
        }
        card.addView(row)
        link(card, R.string.website, WEBSITE) { Links.open(context, WEBSITE) }
        link(card, R.string.licenses, null) { openDocument(DocumentPage.LICENSES) }
        link(card, R.string.privacy, null) { openDocument(DocumentPage.PRIVACY) }
    }

    private fun link(card: LinearLayout, title: Int, subtitle: String?, action: () -> Unit) {
        val label = context.getString(title)
        card.addView(Ui.row(context, 0, label, subtitle, Ui.chevron(context)) { action() })
    }

    private fun diagnostics(): String {
        val schema = LocalizedCatalog.entries(context).first { it.key == SettingKeys.InputSchema.KEY }
        val control = schema.control as SettingControl.Choice
        val stored = StoredSettings.read(SettingsStore(context).raw(), schema)
        return context.getString(
            R.string.diagnostics,
            version,
            "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            "${Build.MANUFACTURER} ${Build.MODEL}",
            control.labels[control.values.indexOf(stored)]
        )
    }

    private companion object {
        const val MANUAL = "https://github.com/metasequoiaime/msime-android#readme"
        const val ISSUES = "https://github.com/metasequoiaime/msime-android/issues"
        const val QQ_GROUP = "829919142"
        const val TELEGRAM = "https://t.me/msimegroup"
        const val WEBSITE = "https://msime.app/"
    }
}
