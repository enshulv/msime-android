package app.msime.android.home

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.widget.LinearLayout
import app.msime.android.R
import app.msime.android.settings.ReleasedEdition
import app.msime.android.settings.closeEditionGuide
import app.msime.android.settings.editionsToGuide
import app.msime.android.settings.pageText
import app.msime.android.settings.showsTraditional
import app.msime.android.settings.upgradeRecords
import app.msime.android.theme.Ui
import com.google.android.material.dialog.MaterialAlertDialogBuilder

internal const val IMPORT_RELEASED_DATA = "app.msime.android.action.IMPORT_RELEASED_DATA"

internal class SingleEditionGuide(private val activity: Activity, private val closed: () -> Unit) {
    private val records = upgradeRecords(activity)

    fun addTo(slot: LinearLayout) {
        val editions = records.editionsToGuide(::installed)
        if (editions.isEmpty()) return
        val title = activity.getString(R.string.home_import)
        slot.addView(Ui.row(activity, 0, title, null, Ui.chevron(activity)) { explain(editions) })
    }

    private fun explain(editions: List<ReleasedEdition>) {
        val traditional = activity.showsTraditional()
        fun shown(text: String) = pageText(text, traditional)
        val names = editions.joinToString("、") { activity.getString(name(it)) }
        val lines = buildList {
            add(activity.getString(R.string.edition_guide_how))
            if (editions.any { it == ReleasedEdition.JAPANESE || it == ReleasedEdition.ZHUYIN }) {
                add(activity.getString(R.string.edition_guide_words))
            }
            if (editions.any { it == ReleasedEdition.VIETNAMESE || it == ReleasedEdition.TIBETAN }) {
                add(activity.getString(R.string.edition_guide_language))
            }
        }
        MaterialAlertDialogBuilder(activity)
            .setTitle(shown(activity.getString(R.string.edition_guide_title, names)))
            .setMessage(shown(lines.joinToString("\n\n")))
            .setPositiveButton(shown(activity.getString(R.string.edition_guide_import))) { _, _ ->
                activity.startActivity(Intent(IMPORT_RELEASED_DATA).setPackage(activity.packageName))
            }
            .setNegativeButton(shown(activity.getString(R.string.edition_guide_close))) { _, _ ->
                records.closeEditionGuide()
                closed()
            }
            .show()
    }

    private fun installed(name: String): Boolean = try {
        activity.packageManager.getPackageInfo(name, 0)
        true
    } catch (error: PackageManager.NameNotFoundException) {
        false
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
