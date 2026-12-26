package app.msime.android.home

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.widget.LinearLayout
import android.widget.TextView
import app.msime.android.R
import app.msime.android.settings.ReleasedEdition
import app.msime.android.settings.closeEditionGuide
import app.msime.android.settings.editionsToGuide
import app.msime.android.settings.upgradeRecords
import app.msime.android.theme.Ui

internal const val IMPORT_RELEASED_DATA = "app.msime.android.action.IMPORT_RELEASED_DATA"

internal class SingleEditionGuide(private val activity: Activity, private val closed: () -> Unit) {
    private val records = upgradeRecords(activity)

    fun addTo(rows: LinearLayout) {
        val editions = records.editionsToGuide(::installed)
        if (editions.isEmpty()) return
        val card = Ui.card(activity)
        val column = card.getChildAt(0) as LinearLayout
        val names = editions.joinToString("、") { activity.getString(name(it)) }
        line(column, activity.getString(R.string.edition_guide_title, names))
        line(column, activity.getString(R.string.edition_guide_how))
        if (editions.any { it == ReleasedEdition.JAPANESE || it == ReleasedEdition.ZHUYIN }) {
            line(column, activity.getString(R.string.edition_guide_words))
        }
        if (editions.any { it == ReleasedEdition.VIETNAMESE || it == ReleasedEdition.TIBETAN }) {
            line(column, activity.getString(R.string.edition_guide_language))
        }
        button(column, R.string.edition_guide_import) {
            activity.startActivity(Intent(IMPORT_RELEASED_DATA).setPackage(activity.packageName))
        }
        button(column, R.string.edition_guide_close) {
            records.closeEditionGuide()
            closed()
        }
        rows.addView(card)
    }

    private fun installed(name: String): Boolean = try {
        activity.packageManager.getPackageInfo(name, 0)
        true
    } catch (error: PackageManager.NameNotFoundException) {
        false
    }

    private fun line(column: LinearLayout, text: String) {
        val view = TextView(activity)
        view.text = text
        val side = Ui.dp(activity, 8f)
        view.setPadding(side, side, side, 0)
        column.addView(view)
    }

    private fun button(column: LinearLayout, label: Int, action: () -> Unit) {
        val view = Ui.button(activity, activity.getString(label), false)
        view.setOnClickListener { action() }
        column.addView(view)
    }

    private fun name(edition: ReleasedEdition): Int = when (edition) {
        ReleasedEdition.PINYIN -> R.string.edition_pinyin
        ReleasedEdition.WUBI -> R.string.edition_wubi
        ReleasedEdition.JAPANESE -> R.string.edition_japanese
        ReleasedEdition.ZHUYIN -> R.string.edition_zhuyin
        ReleasedEdition.VIETNAMESE -> R.string.edition_vietnamese
        ReleasedEdition.TIBETAN -> R.string.edition_tibetan
    }
}
