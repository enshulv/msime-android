package app.msime.android.home

import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.provider.Settings
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import app.msime.android.R
import app.msime.android.data.dataExecutor
import app.msime.android.packs.BUILT_IN_SOUNDS
import app.msime.android.packs.Enabling
import app.msime.android.packs.Pack
import app.msime.android.packs.PackContent
import app.msime.android.packs.PackKind
import app.msime.android.packs.PackReader
import app.msime.android.packs.PackStore
import app.msime.android.packs.UnreadablePack
import app.msime.android.settings.CustomSchemeChoice
import app.msime.android.settings.HelpcodeUse
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.read
import app.msime.android.theme.ThemeManager
import app.msime.android.theme.Ui
import app.msime.android.theme.pageContent
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.io.File
import java.io.IOException

private val BUILT_IN_NAMES = listOf(
    R.string.packs_sound_default,
    R.string.packs_sound_typewriter,
    R.string.packs_sound_bubble,
    R.string.packs_sound_8bit,
    R.string.packs_sound_woodblock
)

class PacksActivity : AppCompatActivity() {
    private lateinit var rows: LinearLayout
    private val store by lazy { PackStore.at(filesDir) }
    private val settings by lazy { SettingsStore(this) }
    private val helpcode by lazy { PackHelpcode(filesDir, CustomSchemeChoice(settings)) }

    private val opener = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) receive(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.applyToActivity(this)
        super.onCreate(savedInstanceState)
        rows = pageContent(title.toString())
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        rows.removeAllViews()
        val listing = store.listing()
        if (listing.packs.isEmpty()) note(rows, getString(R.string.packs_empty))
        for (pack in listing.packs) row(pack.name, summary(pack)) { open(pack, listing.packs) }
        if (commandsWaiting(listing.packs)) {
            row(getString(R.string.packs_commands_off), getString(R.string.packs_commands_turn_on)) {
                settings.setBool(SettingKeys.UtilityCommand.STORAGE, true)
                refresh()
            }
        }
        val sounds = sounds(listing.packs)
        val chosen = sounds.firstOrNull { it.first == store.chosenSound() }?.second
        row(getString(R.string.packs_kind_sound), chosen ?: getString(R.string.packs_sound_system)) {
            chooseSound(sounds)
        }
        row(getString(R.string.packs_import), getString(R.string.packs_import_hint)) { opener.launch(arrayOf("*/*")) }
        if (listing.unused > 0) note(rows, getString(R.string.packs_unused, listing.unused))
        for (broken in listing.unreadable) {
            row(broken.id, getString(R.string.packs_unreadable, getString(broken.kind.label))) { discard(broken) }
        }
    }

    private fun row(title: String, subtitle: String?, onClick: () -> Unit) {
        rows.addView(Ui.row(this, 0, title, subtitle, null) { onClick() })
    }

    private fun commandsWaiting(packs: List<Pack>): Boolean = !settings.read(SettingKeys.UtilityCommand) &&
        packs.any { it.kind == PackKind.COMMAND_TABLE && store.isEnabled(it.kind, it.id) }

    private fun summary(pack: Pack): String {
        val kind = getString(pack.kind.label)
        val states = when (pack.kind.reader) {
            PackReader.KEY_SOUNDS, PackReader.COMMAND_MODE, PackReader.PHRASE_CANDIDATES, PackReader.SYMBOL_PANEL ->
                listOf(if (store.isEnabled(pack.kind, pack.id)) R.string.packs_on else R.string.packs_off)

            PackReader.SCHEME_HELPCODE -> helpcode.inUse(pack).map {
                when (it) {
                    HelpcodeUse.QUANPIN -> R.string.packs_quanpin_using
                    HelpcodeUse.SHUANGPIN -> R.string.packs_shuangpin_using
                }
            }

            PackReader.NOTHING_YET -> listOf(R.string.packs_wordbook_kept)
        }
        val skipped = (pack.content as? PackContent.Helpcode)?.skipped?.takeIf { it > 0 }
            ?.let { getString(R.string.packs_helpcode_skipped, it) }
        return (listOf(kind) + states.map(::getString) + listOfNotNull(skipped)).joinToString(" · ")
    }

    private fun open(pack: Pack, listed: List<Pack>) {
        val actions = ArrayList<Pair<Int, () -> Unit>>()
        if (pack.kind.enabling != Enabling.NEVER) {
            val on = store.isEnabled(pack.kind, pack.id)
            actions.add((if (on) R.string.packs_disable else R.string.packs_enable) to { turn(pack, !on) })
        }
        if (pack.kind.reader == PackReader.SCHEME_HELPCODE) {
            actions.add(R.string.packs_use_quanpin to { use(pack, HelpcodeUse.QUANPIN) })
            actions.add(R.string.packs_use_shuangpin to { use(pack, HelpcodeUse.SHUANGPIN) })
        }
        val at = listed.indexOfFirst { it.key == pack.key }
        if (at > 0) actions.add(R.string.packs_up to { swap(listed, at, at - 1) })
        if (at < listed.lastIndex) actions.add(R.string.packs_down to { swap(listed, at, at + 1) })
        actions.add(R.string.packs_details to { describe(pack) })
        actions.add(R.string.packs_delete to { delete(pack) })
        MaterialAlertDialogBuilder(this)
            .setTitle(pack.name)
            .setItems(actions.map { getString(it.first) }.toTypedArray()) { _, which -> actions[which].second() }
            .show()
    }

    private fun turn(pack: Pack, on: Boolean) {
        writing {
            if (!store.setEnabled(pack.kind, pack.id, on)) {
                Toast.makeText(this, R.string.packs_table_full, Toast.LENGTH_LONG).show()
            } else if (on && pack.kind == PackKind.SOUND) {
                makeAudible()
            }
        }
    }

    private fun sounds(packs: List<Pack>): List<Pair<String, String>> =
        BUILT_IN_SOUNDS.zip(BUILT_IN_NAMES.map(::getString)) +
            packs.filter { it.kind == PackKind.SOUND }.map { it.id to it.name }

    private fun chooseSound(sounds: List<Pair<String, String>>) {
        val labels = listOf(getString(R.string.packs_sound_system)) + sounds.map { it.second }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.packs_kind_sound)
            .setItems(labels.toTypedArray()) { _, which ->
                writing {
                    if (which == 0) {
                        store.chosenSound()?.let { store.setEnabled(PackKind.SOUND, it, false) }
                    } else {
                        store.setEnabled(PackKind.SOUND, sounds[which - 1].first, true)
                        makeAudible()
                    }
                }
            }
            .show()
    }

    private fun makeAudible() {
        val mode = settings.soundMode()
        val system = Settings.System.getInt(contentResolver, Settings.System.SOUND_EFFECTS_ENABLED, 1) == 1
        if (mode == SettingsStore.FEEDBACK_ENABLED || (mode == SettingsStore.FEEDBACK_FOLLOW_SYSTEM && system)) return
        settings.setInt(SettingKeys.AndroidSoundMode.STORAGE, SettingsStore.FEEDBACK_ENABLED)
    }

    private fun use(pack: Pack, use: HelpcodeUse) {
        if (!helpcode.conflicts(pack)) return select(pack, use)
        MaterialAlertDialogBuilder(this)
            .setMessage(getString(R.string.packs_helpcode_overwrite, pack.id))
            .setPositiveButton(R.string.packs_replace) { _, _ -> select(pack, use) }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun select(pack: Pack, use: HelpcodeUse) {
        if (!helpcode.use(pack, use)) {
            Toast.makeText(this, R.string.packs_error_not_stored, Toast.LENGTH_LONG).show()
        } else if (!helpcodeOn(use)) {
            Toast.makeText(this, R.string.packs_helpcode_off, Toast.LENGTH_LONG).show()
        }
        refresh()
    }

    private fun helpcodeOn(use: HelpcodeUse): Boolean {
        val switches = when (use) {
            HelpcodeUse.QUANPIN -> listOf(SettingKeys.HelpcodeQuanpinHelpcode)

            HelpcodeUse.SHUANGPIN -> listOf(
                SettingKeys.HelpcodeShuangpinHelpcode,
                SettingKeys.HelpcodeShuangpinMidSentenceHelpcode,
                SettingKeys.HelpcodeShuangpinDirectHelpcode
            )
        }
        return switches.any { settings.read(it) }
    }

    private fun swap(listed: List<Pack>, from: Int, to: Int) {
        val keys = listed.map { it.key }.toMutableList()
        keys[from] = keys[to].also { keys[to] = keys[from] }
        writing { store.reorder(keys) }
    }

    private fun describe(pack: Pack) {
        val lines = listOfNotNull(
            getString(pack.kind.label),
            getString(R.string.packs_detail_version, pack.version),
            pack.author?.let { getString(R.string.packs_detail_author, it) },
            getString(R.string.packs_detail_license, pack.license),
            pack.description
        )
        tell(pack.name, lines.joinToString("\n"))
    }

    private fun delete(pack: Pack) {
        confirmDelete(pack.name) {
            val table = helpcodeTable(pack)
            writing { store.remove(pack.kind, pack.id) }
            if (table != null && !store.directory(pack.kind, pack.id).exists()) helpcode.withdraw(pack.id, table)
            refresh()
        }
    }

    private fun discard(broken: UnreadablePack) {
        confirmDelete(broken.id) { writing { store.remove(broken.kind, broken.id) } }
    }

    private fun confirmDelete(name: String, delete: () -> Unit) {
        MaterialAlertDialogBuilder(this)
            .setMessage(getString(R.string.packs_delete_confirm, name))
            .setPositiveButton(R.string.confirm) { _, _ -> delete() }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun writing(change: () -> Unit) {
        try {
            change()
        } catch (error: IOException) {
            Toast.makeText(this, R.string.packs_error_not_stored, Toast.LENGTH_LONG).show()
        }
        refresh()
    }

    private fun helpcodeTable(pack: Pack): ByteArray? =
        if (pack.kind == PackKind.HELPCODE) runCatching { helpcode.table(pack) }.getOrNull() else null

    private fun tell(title: String, message: String) {
        MaterialAlertDialogBuilder(this)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton(R.string.close, null)
            .show()
    }

    private fun receive(uri: Uri) {
        val name = displayName(uri)
        val scratch = File(cacheDir, "pack-import")
        dataExecutor.execute {
            val outcome = runCatching {
                val input = requireNotNull(contentResolver.openInputStream(uri))
                input.use { stagePack(store, scratch, name, it) }
            }
            runOnUiThread { outcome.fold(::offer, ::refused) }
        }
    }

    private fun refused(error: Throwable) {
        if (isFinishing || isDestroyed) return
        tell(getString(R.string.packs_failed), resources.describePackFailure(error))
    }

    private fun offer(staged: PackStore.Staged) {
        if (isFinishing || isDestroyed) return staged.discard()
        if (!staged.replaces) return install(staged)
        MaterialAlertDialogBuilder(this)
            .setMessage(getString(R.string.packs_replace_confirm, staged.pack.name))
            .setPositiveButton(R.string.packs_replace) { _, _ -> install(staged) }
            .setNegativeButton(R.string.cancel) { _, _ -> staged.discard() }
            .setOnCancelListener { staged.discard() }
            .show()
    }

    private fun install(staged: PackStore.Staged) {
        val replaced = store.installed(staged.pack.kind).firstOrNull { it.id == staged.pack.id }
        val old = replaced?.let(::helpcodeTable)
        dataExecutor.execute {
            val outcome = runCatching {
                staged.commit()
                if (old != null) helpcode.refresh(staged.pack, old)
            }
            runOnUiThread { outcome.fold({ installed(staged.pack) }, ::refused) }
        }
    }

    private fun installed(pack: Pack) {
        if (isFinishing || isDestroyed) return
        refresh()
        val dialog = MaterialAlertDialogBuilder(this)
            .setMessage(getString(R.string.packs_imported, pack.name))
            .setNegativeButton(R.string.close, null)
        if (pack.kind.enabling != Enabling.NEVER && !store.isEnabled(pack.kind, pack.id)) {
            dialog.setPositiveButton(R.string.packs_enable) { _, _ -> turn(pack, true) }
        }
        dialog.show()
    }

    private fun displayName(uri: Uri): String =
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        } ?: uri.lastPathSegment.orEmpty()
}
