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
import app.msime.android.settings.SettingsActivity
import app.msime.android.settings.closeReleasedNotice
import app.msime.android.settings.upgradeRecords
import app.msime.android.theme.Ui
import app.msime.android.upgrade.CRASHED
import app.msime.android.upgrade.Category
import app.msime.android.upgrade.ImportResult
import app.msime.android.upgrade.LegacyUpgrade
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

private val COUNTED = mapOf(
    "wordbooks" to R.string.released_data_wordbooks,
    "progress" to R.string.released_data_progress,
    "skins_skipped" to R.string.released_data_skins_skipped,
    "imported_skins" to R.string.released_data_imported_skins,
    "replies" to R.string.released_data_replies,
    "plugins" to R.string.released_data_plugins,
    "mentions" to R.string.released_data_mentions,
    "habits" to R.string.released_data_habits,
    "ranked_far" to R.string.released_data_ranked_far,
    "builtin_words" to R.string.released_data_builtin_words,
    "typo" to R.string.released_data_typo,
    "selection_counts" to R.string.released_data_selection_counts,
    "phrase_slots" to R.string.released_data_phrase_slots,
    "batch_skipped" to R.string.released_data_batch_skipped,
    "positions_unconverted" to R.string.released_data_positions_unconverted,
    "service_key" to R.string.released_data_service_key,
    "webdav_unused" to R.string.released_data_webdav_unused,
    "guest_clipboard" to R.string.released_data_guest_clipboard,
    "clipboard_withheld" to R.string.released_data_clipboard_withheld,
    "clipboard_off" to R.string.released_data_clipboard_off,
    "clipboard_categories" to R.string.released_data_clipboard_categories,
    "voice_models" to R.string.released_data_voice_models,
    "broken_phrase_table" to R.string.released_data_broken_phrase_table,
    "broken_collection" to R.string.released_data_broken_collection,
    "broken_helpcode_pack" to R.string.released_data_broken_helpcode_pack,
    "phrase_positions" to R.string.released_data_phrase_positions,
    "nine_key_symbols" to R.string.released_data_nine_key_symbols,
    "pending_restore" to R.string.released_data_pending_restore,
    "corrupt_backup" to R.string.released_data_corrupt_backup,
    "other_files" to R.string.released_data_other_files
)

private val PLAIN = mapOf(
    "looks" to R.string.released_data_looks,
    "clocks" to R.string.released_data_clocks,
    "custom_translation" to R.string.released_data_custom_translation,
    "ai_key_carried" to R.string.released_data_ai_key,
    "translation_ai" to R.string.released_data_translation_ai,
    "ai_key_unplaced" to R.string.released_data_ai_key_unplaced,
    "nine_key_custom" to R.string.released_data_nine_key_custom,
    "account" to R.string.released_data_account,
    "guest_mode" to R.string.released_data_guest_mode,
    "statistics_auth" to R.string.released_data_statistics_auth,
    "snapshot_requests" to R.string.released_data_snapshot_requests,
    "layout_needs_editing" to R.string.released_data_layout_needs_editing,
    "webdav_remote" to R.string.released_data_webdav_remote,
    "old_settings_unreadable" to R.string.released_data_old_settings_unreadable,
    "shuangpin_copies_owed" to R.string.released_data_shuangpin_owed
)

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
        val missing = upgrade.unsupported().sorted().map { describe(upgrade, it) }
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
        val notices = upgrade.notices().filterNot { it.startsWith("phrases_") || it.startsWith("translation_entries:") }
        for (notice in notices.sorted()) line(describe(upgrade, notice))
        for (note in phraseNotes(this, upgrade) + translationNotes(this, upgrade)) line(note)
        if (released) for (note in skinNotes(this)) line(note)
        if (offersPhraseSwitch(this, upgrade)) {
            button(R.string.released_data_phrases_setting) {
                startActivity(
                    Intent(this, SettingsActivity::class.java)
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
        if (upgrade.unsupported().any { it.startsWith("clipboard_withheld:") }) {
            button(R.string.released_data_bring_clipboard) {
                upgrade.bringClipboard()
                show()
            }
        }
        if (upgrade.unsupported().any { it.startsWith("disabled_phrases:") }) {
            button(R.string.released_data_add_phrases) { addPhrases() }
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

    private fun addPhrases() {
        Thread {
            val target = runCatching { releasedDataTarget(applicationContext) }.getOrElse { error ->
                main.post { cannotPrepare(error.javaClass.simpleName) }
                return@Thread
            }
            main.post(object : Runnable {
                override fun run() {
                    var added = false
                    if (!UpgradeGate.applyIfFree {
                            added =
                                releasedUpgradeHere(this@ReleasedDataActivity).bringDisabledPhrases(target)
                        }
                    ) {
                        main.postDelayed(this, RETRY_MILLIS)
                        return
                    }
                    target.close()
                    report(if (added) ImportResult.IMPORTED else ImportResult.FAILED)
                }
            })
        }.start()
    }

    private fun cannotPrepare(reason: String) {
        Toast.makeText(this, getString(R.string.released_data_cannot_prepare, reason), Toast.LENGTH_LONG).show()
    }

    private fun report(result: ImportResult) {
        val message = when (result) {
            ImportResult.IMPORTED -> R.string.released_data_imported
            ImportResult.NOT_RECOGNIZED -> R.string.released_data_unknown
            ImportResult.DAMAGED -> R.string.released_data_damaged
            ImportResult.FAILED -> R.string.released_data_not_stored
        }
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        if (!isDestroyed) show()
    }

    private fun describe(upgrade: LegacyUpgrade, item: String): String {
        val kind = item.substringBefore(':')
        val raw = item.substringAfter(':')
        val detail = if (raw == "?") getString(R.string.released_data_uncounted) else raw
        if (kind == "disabled_phrases") {
            val names = upgrade.disabledTableNames().joinToString(getString(R.string.released_data_name_gap))
            val text = if (upgrade.phraseTablesUnsorted()) {
                R.string.released_data_unsorted_phrases
            } else {
                R.string.released_data_disabled_phrases
            }
            return getString(text, detail, names)
        }
        COUNTED[kind]?.let { return getString(it, detail) }
        PLAIN[item.removeSuffix(":?")]?.let { return getString(it) }
        return when {
            kind == "statistics" -> getString(R.string.released_data_statistics_reset, statisticNames(detail))
            item == "broken_file:android-settings.json" -> getString(R.string.released_data_broken_device, detail)
            item == "broken_file:CustomSkins/library.json" -> getString(R.string.released_data_broken_skins)
            kind == "broken_file" -> getString(R.string.released_data_broken_file, detail)
            item == "feature:translation" -> getString(R.string.released_data_translation)
            item == "feature:ai" -> getString(R.string.released_data_ai)
            kind == "words_skipped" -> getString(R.string.released_data_words_skipped, detail)
            kind == "words_unranked" -> getString(R.string.released_data_words_unranked, detail)
            kind == "clipboard_skipped" -> getString(R.string.released_data_clipboard_skipped, detail)
            item == "backup:partial" -> getString(R.string.released_data_partial)
            item == "edition:japanese" -> getString(R.string.released_data_japanese_words)
            item == "edition:zhuyin" -> getString(R.string.released_data_zhuyin_words)
            item == "edition:vietnamese" -> getString(R.string.released_data_vietnamese)
            item == "edition:tibetan" -> getString(R.string.released_data_tibetan)
            kind == "skipped" -> getString(R.string.released_data_skipped, detail)
            kind == "backup_skins" -> getString(R.string.released_data_backup_skins, detail)
            kind == "backup_skins_brought" -> getString(R.string.released_data_backup_skins_brought, detail)
            kind == "notes" -> getString(R.string.released_data_notes, detail)
            kind == "categories" -> getString(R.string.released_data_categories, detail)
            kind == "collections" -> getString(R.string.released_data_collections, detail)
            kind == "cantonese" -> getString(R.string.released_data_cantonese, detail)
            kind == "english" -> getString(R.string.released_data_english, detail)
            kind == "scheme" -> getString(R.string.released_data_scheme, detail)
            kind == "keyboard" -> getString(R.string.released_data_keyboard, detail)
            kind == "fuzzy" -> getString(R.string.released_data_fuzzy, detail)
            kind == "shuangpin" -> getString(R.string.released_data_shuangpin)
            kind == "helpcode" -> getString(R.string.released_data_helpcode, detail)
            kind == "kept_off" -> keptOff(detail)
            kind == "asr" -> getString(R.string.released_data_asr, detail)
            kind == "polish" -> getString(R.string.released_data_polish, detail)
            else -> getString(R.string.released_data_secret, detail)
        }
    }

    private fun statisticNames(detail: String): String = detail.split(',')
        .joinToString("、") { name -> STATISTICS_NAMES[name]?.let(::getString) ?: name }
}
