package app.msime.android.ime

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import app.msime.android.R
import app.msime.android.home.SubPageActivity
import app.msime.android.settings.LocalizedCatalog
import app.msime.android.settings.SettingControl
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingPage
import app.msime.android.settings.SettingsActivity
import app.msime.android.settings.closeReleasedNotice
import app.msime.android.settings.pageToast
import app.msime.android.settings.upgradeRecords
import app.msime.android.theme.Ui
import app.msime.android.upgrade.CRASHED
import app.msime.android.upgrade.Category
import app.msime.android.upgrade.ImportResult
import app.msime.android.upgrade.LegacyUpgrade
import app.msime.android.upgrade.NoteKind
import app.msime.android.upgrade.NoteWording
import app.msime.android.upgrade.Opening
import app.msime.android.upgrade.UpgradeGate
import app.msime.android.upgrade.UpgradeRunner
import app.msime.android.upgrade.WAITING_SETTINGS
import app.msime.android.upgrade.keepsReleasedContent
import app.msime.android.upgrade.releasedDataTarget
import app.msime.android.upgrade.removeReleasedData
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.io.IOException

private const val LARGEST_FILE = 64 * 1024 * 1024
private const val RETRY_MILLIS = 500L

private val STATISTICS_NAMES = mapOf(
    "selections" to R.string.released_data_stat_selections,
    "sources" to R.string.released_data_stat_sources,
    "longestRun" to R.string.released_data_stat_longest_run,
    "achievements" to R.string.released_data_stat_achievements,
    "dailyVoiceMs" to R.string.released_data_stat_voice,
    "skinsTried" to R.string.released_data_stat_skins,
    "efficiency" to R.string.released_data_stat_efficiency,
    "dailyKeyLanguages" to R.string.released_data_stat_key_languages,
    "dailyKeys" to R.string.released_data_stat_keys
)

class ReleasedDataActivity : SubPageActivity() {
    private lateinit var column: LinearLayout
    private val main = Handler(Looper.getMainLooper())
    private val refresh = Runnable { show() }
    private val picker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) read(uri)
    }

    override fun content(): View {
        column = LinearLayout(this)
        column.orientation = LinearLayout.VERTICAL
        val side = Ui.dp(this, 24f)
        column.setPadding(side, side, side, side)
        return ScrollView(this).apply { addView(column) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        show()
    }

    override fun onDestroy() {
        main.removeCallbacks(refresh)
        super.onDestroy()
    }

    private fun show() {
        column.removeAllViews()
        main.removeCallbacks(refresh)
        val upgrade = releasedUpgradeHere(this)
        val released = upgrade.hasReleasedData()
        if (released && !upgrade.settled()) {
            UpgradeRunner.start(this, upgrade)
            line(getString(R.string.released_data_working))
            main.postDelayed(refresh, RETRY_MILLIS)
            return
        }
        if (released) upgradeRecords(this).closeReleasedNotice()
        val failed = upgrade.failures().keys
        val missing = upgrade.unsupported().filter(NoteKind.Companion::isShown).sorted()
            .map { describe(it, released) }.distinct()
        if (!released) {
            line(getString(R.string.released_data_none))
            line(getString(R.string.released_data_how_to_export))
        } else if (failed.isEmpty() && missing.isEmpty()) {
            line(getString(R.string.released_data_all))
        } else if (missing.isNotEmpty()) {
            line(getString(R.string.released_data_partly))
        }
        val unforsaken = upgrade.unforsaken()
        val notCarried = upgrade.failures().map { (category, reason) -> failure(upgrade, category, reason) } + missing
        for (category in unforsaken) line(failure(upgrade, category, upgrade.failures().getValue(category)))
        for (item in missing) line(item)
        val notices = upgrade.notices().filter(NoteKind.Companion::isShown)
        for (notice in notices.sorted().map { describe(it, released) }.distinct()) line(notice)
        for (note in phraseNotes(this, upgrade) + translationNotes(this, upgrade)) line(note)
        if (offersPhraseSwitch(this, upgrade)) {
            button(R.string.released_data_phrases_setting) {
                startActivity(
                    Intent(this, SettingsActivity::class.java)
                        .putExtra(SettingsActivity.EXTRA_PAGE, SettingPage.CANDIDATES.name)
                        .putExtra(SettingsActivity.EXTRA_ANCHOR, SettingKeys.UtilityQuickPhraseCandidates.KEY)
                )
            }
        }
        if (unforsaken.isNotEmpty() || upgrade.skipped() > 0) {
            button(R.string.released_data_retry) {
                upgrade.retry()
                show()
            }
        }
        if (upgrade.unsupported().any { NoteKind.of(it) == NoteKind.CLIPBOARD_WITHHELD }) {
            button(R.string.released_data_bring_clipboard) {
                upgrade.bringClipboard()
                show()
            }
        }
        button(R.string.released_data_import) { picker.launch(arrayOf("*/*")) }
        if (released) offerRemoval(upgrade, failed.isNotEmpty(), notCarried)
    }

    private fun offerRemoval(upgrade: LegacyUpgrade, incomplete: Boolean, notCarried: List<String>) {
        val unforsaken = upgrade.unforsaken()
        if (unforsaken.isNotEmpty()) {
            line(getString(R.string.released_data_retry_first))
            for (category in unforsaken) {
                button(getString(R.string.released_data_forsake, getString(categoryName(category)))) {
                    confirmForsaking(upgrade, category)
                }
            }
        } else if (keepsReleasedContent(this)) {
            line(getString(R.string.released_data_kept_for_later))
        } else {
            button(R.string.released_data_remove) { confirmRemoval(incomplete, notCarried) }
        }
    }

    private fun confirmForsaking(upgrade: LegacyUpgrade, category: Category) {
        val name = getString(categoryName(category))
        val held = upgrade.held(category)?.toString() ?: getString(R.string.released_data_uncounted)
        MaterialAlertDialogBuilder(this)
            .setTitle(getString(R.string.released_data_forsake, name))
            .setMessage(getString(R.string.released_data_forsake_confirm, name, held))
            .setNegativeButton(R.string.released_data_cancel, null)
            .setPositiveButton(R.string.released_data_forsake_yes) { _, _ ->
                upgrade.forsake(category)
                show()
            }
            .show()
    }

    private fun failure(upgrade: LegacyUpgrade, category: Category, reason: String): String = if (reason == CRASHED) {
        getString(R.string.released_data_crashed, getString(categoryName(category)))
    } else if (upgrade.timesFailed(category) == 0) {
        val text = if (reason == WAITING_SETTINGS) {
            R.string.released_data_waiting_settings
        } else {
            R.string.released_data_waiting
        }
        getString(text, getString(categoryName(category)))
    } else {
        val text = if (upgrade.paused(category)) R.string.released_data_paused else R.string.released_data_failed
        getString(text, getString(categoryName(category)), upgrade.timesFailed(category))
    }

    private fun keptOff(detail: String): String {
        val entries = LocalizedCatalog.entries(this)
        val title = entries.first { it.storage == detail.substringBefore('@') }.title
        val recognizer = detail.substringAfter('@', "")
        if (recognizer.isEmpty()) return getString(R.string.released_data_kept_off, title)
        val choice = entries.first { it.storage == SettingKeys.VoiceInputAsrProvider.STORAGE }
            .control as SettingControl.Choice
        val service = choice.labels[choice.values.indexOf(recognizer)]
        return getString(R.string.released_data_kept_off_service, title, service)
    }

    private fun line(text: String) {
        val view = TextView(this)
        view.textSize = 16f
        view.text = text
        view.setPadding(0, 0, 0, Ui.dp(this, 12f))
        column.addView(view)
    }

    private fun button(label: Int, action: () -> Unit) = button(getString(label), action)

    private fun button(label: String, action: () -> Unit) {
        val view = Ui.button(this, label, false)
        view.setOnClickListener { action() }
        column.addView(view)
    }

    private fun confirmRemoval(incomplete: Boolean, notCarried: List<String>) {
        val warning = getString(R.string.released_data_remove_confirm)
        val lost = if (notCarried.isEmpty()) {
            emptyList()
        } else {
            listOf(getString(R.string.released_data_remove_lost) + notCarried.joinToString("") { "\n· $it" })
        }
        val failure = listOfNotNull(getString(R.string.released_data_remove_failed).takeIf { incomplete })
        val message = (failure + lost + warning).joinToString("\n\n")
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.released_data_remove)
            .setMessage(message)
            .setNegativeButton(R.string.released_data_cancel, null)
            .setPositiveButton(R.string.released_data_delete) { _, _ ->
                removeReleasedData(this)
                show()
            }
            .show()
    }

    private fun read(uri: Uri) {
        Thread {
            val bytes = try {
                contentResolver.openInputStream(uri)?.use { it.readBytes() }?.takeIf { it.size <= LARGEST_FILE }
            } catch (error: IOException) {
                null
            }
            if (bytes == null) {
                main.post { report(ImportResult.DAMAGED) }
                return@Thread
            }
            val opening = releasedUpgradeHere(this).openImport(bytes) { releasedDataTarget(applicationContext) }
            if (opening !is Opening.Ready) {
                main.post { cannotPrepare((opening as Opening.Unavailable).reason) }
                return@Thread
            }
            val import = opening.import
            val target = opening.target
            main.post(object : Runnable {
                override fun run() {
                    var more = true
                    if (!UpgradeGate.applyIfFree { more = import.step() }) {
                        main.postDelayed(this, RETRY_MILLIS)
                    } else if (more) {
                        main.post(this)
                    } else {
                        Thread {
                            import.seal(target)
                            target.close()
                            main.post { report(import.result) }
                        }.start()
                    }
                }
            })
        }.start()
    }

    private fun cannotPrepare(reason: String) {
        pageToast(getString(R.string.released_data_cannot_prepare, reason), Toast.LENGTH_LONG)
    }

    private fun report(result: ImportResult) {
        val message = when (result) {
            ImportResult.IMPORTED -> R.string.released_data_imported
            ImportResult.NOT_RECOGNIZED -> R.string.released_data_unknown
            ImportResult.DAMAGED -> R.string.released_data_damaged
            ImportResult.FAILED -> R.string.released_data_not_stored
        }
        pageToast(message, Toast.LENGTH_LONG)
        if (!isDestroyed) show()
    }

    private fun describe(item: String, released: Boolean): String {
        val raw = item.substringAfter(':')
        val detail = if (raw == "?") getString(R.string.released_data_uncounted) else raw
        return when (val wording = NoteKind.of(item)?.wording) {
            is NoteWording.Message -> getString(if (released) wording.text else wording.withOldDataGone, detail)

            NoteWording.StatisticsReset ->
                getString(R.string.released_data_statistics_reset, statisticNames(detail))

            NoteWording.KeptOff -> keptOff(detail)

            NoteWording.Unshown, null -> getString(
                if (released) R.string.released_data_unexplained else R.string.released_data_unexplained_gone
            )
        }
    }

    private fun statisticNames(detail: String): String = detail.split(',')
        .joinToString("、") { name -> STATISTICS_NAMES[name]?.let(::getString) ?: name }
}
