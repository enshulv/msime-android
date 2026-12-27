/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.home

import android.content.Context
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import app.msime.android.R
import app.msime.android.data.dataExecutor
import app.msime.android.skin.ImportOutcome
import app.msime.android.skin.Look
import app.msime.android.skin.MAX_IMPORT_CHARS
import app.msime.android.skin.MAX_SKINS
import app.msime.android.skin.SkinChoice
import app.msime.android.skin.SkinDesign
import app.msime.android.skin.SkinEntry
import app.msime.android.skin.SkinLibrary
import app.msime.android.theme.ThemeManager
import app.msime.android.theme.Ui
import app.msime.android.theme.pageContent
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.io.IOException
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val SHOWN_DARK = "shown_dark"
private const val PREVIEW_HEIGHT_DP = 96f
private const val GAP_DP = 8f
private const val SELECTED = "✓ "
private val LIGHT_PRESETS = listOf("light", "paper")
private val DARK_PRESETS = listOf("shuishan", "night", "ink")
private val UNSAFE_IN_A_FILE_NAME = Regex("[\\p{Cc}\\s/\\\\:*?\"<>|]")

private fun previewOf(context: Context, design: SkinDesign): Drawable =
    ColorDrawable(design.background or (0xFF shl 24))

class SkinsActivity : AppCompatActivity() {
    private val library by lazy { SkinLibrary.of(this) }
    private val choice by lazy { SkinChoice.of(this) }
    private lateinit var rows: LinearLayout
    private var dark = false
    private var exporting: String? = null
    private val previews = HashMap<SkinEntry, Drawable>()

    private val opener = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) receive(uri)
    }

    private val creator = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val id = exporting
        exporting = null
        if (uri != null && id != null) writeExport(uri, id)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.applyToActivity(this)
        super.onCreate(savedInstanceState)
        dark = savedInstanceState?.getBoolean(SHOWN_DARK) ?: ThemeManager.isDark(this)
        exporting = savedInstanceState?.getString(SKIN_TO_EXPORT)
        rows = pageContent(title.toString())
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(SHOWN_DARK, dark)
        outState.putString(SKIN_TO_EXPORT, exporting)
    }

    override fun onResume() {
        super.onResume()
        show()
    }

    private fun show() {
        rows.removeAllViews()
        rows.addView(Ui.row(this, 0, getString(R.string.skins_not_drawn_yet), null, null, null))
        rows.addView(modeSwitch())
        val picked = choice.picked(dark)
        rows.addView(Ui.sectionHeader(this, getString(R.string.skins_built_in)))
        option(getString(R.string.skins_follow), picked == null) { choice.choose(dark, null) }
        val names = resources.getStringArray(R.array.skins_preset_names)
        for ((id, name) in (LIGHT_PRESETS + DARK_PRESETS).zip(names)) {
            if (id !in if (dark) DARK_PRESETS else LIGHT_PRESETS) continue
            option(name, picked == Look.Theme(id)) { choice.choose(dark, Look.Theme(id)) }
        }
        rows.addView(Ui.sectionHeader(this, getString(R.string.skins_mine)))
        val skins = library.list()
        if (skins.isEmpty()) rows.addView(Ui.row(this, 0, getString(R.string.skins_none), null, null, null))
        for (skin in skins) rows.addView(card(skin, (picked as? Look.Design)?.id == skin.id))
        rows.addView(
            Ui.row(this, 0, getString(R.string.skins_import), getString(R.string.skins_import_summary), null) {
                opener.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
            }
        )
    }

    private fun modeSwitch(): View {
        val group = MaterialButtonToggleGroup(this)
        group.isSingleSelection = true
        group.isSelectionRequired = true
        val buttons = listOf(R.string.skins_light to false, R.string.skins_dark to true).map { (label, forDark) ->
            val button = Ui.button(this, getString(label), true)
            button.id = View.generateViewId()
            button.isCheckable = true
            group.addView(button)
            button.setOnClickListener {
                dark = forDark
                show()
            }
            button to forDark
        }
        group.check(buttons.first { it.second == dark }.first.id)
        return group
    }

    private fun option(name: String, selected: Boolean, choose: () -> Unit) {
        val title = if (selected) SELECTED + name else name
        rows.addView(
            Ui.row(this, 0, title, null, null) {
                choose()
                show()
            }
        )
    }

    private fun preview(skin: SkinEntry): Drawable {
        val context = applicationContext
        val skins = library
        return previews.getOrPut(skin) {
            LazyPreview { skins.design(skin.id)?.let { previewOf(context, it) } }
        }
    }

    private fun card(skin: SkinEntry, selected: Boolean): View {
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.setPadding(0, Ui.dp(this, GAP_DP), 0, Ui.dp(this, GAP_DP))
        val preview = View(this)
        preview.background = preview(skin)
        card.addView(
            preview,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, PREVIEW_HEIGHT_DP))
        )
        val line = LinearLayout(this)
        line.gravity = Gravity.CENTER_VERTICAL
        val name = TextView(this)
        name.text = if (selected) SELECTED + skin.name else skin.name
        line.addView(name, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val more: MaterialButton = Ui.button(this, getString(R.string.skins_more_label), true)
        more.contentDescription = getString(R.string.skins_more, skin.name)
        more.setOnClickListener { actions(skin) }
        line.addView(more)
        card.addView(line)
        card.setOnClickListener { select(skin.id) }
        return card
    }

    private fun select(id: String) {
        val design = library.design(id) ?: return tell(getString(R.string.skins_unreadable_one))
        choice.choose(dark, Look.Design(id, design))
        show()
    }

    private fun actions(skin: SkinEntry) {
        val actions = listOf(
            getString(R.string.skins_rename) to { rename(skin) },
            getString(R.string.skins_export) to { export(skin) },
            getString(R.string.skins_delete) to { delete(skin) }
        )
        MaterialAlertDialogBuilder(this)
            .setTitle(skin.name)
            .setItems(actions.map { it.first }.toTypedArray()) { _, which -> actions[which].second() }
            .show()
    }

    private fun rename(skin: SkinEntry) {
        val field = EditText(this)
        field.isSingleLine = true
        field.setText(skin.name)
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.skins_rename)
            .setView(field)
            .setPositiveButton(R.string.confirm) { _, _ ->
                stored {
                    if (!library.rename(skin.id, field.text.toString())) tell(getString(R.string.skins_bad_name))
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun delete(skin: SkinEntry) {
        MaterialAlertDialogBuilder(this)
            .setTitle(getString(R.string.skins_delete_title, skin.name))
            .setMessage(R.string.skins_delete_message)
            .setPositiveButton(R.string.skins_delete) { _, _ ->
                stored { if (library.delete(skin.id)) choice.forget(skin.id) }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun stored(change: () -> Unit) {
        try {
            change()
        } catch (error: IOException) {
            tell(getString(R.string.skins_not_saved))
        }
        show()
    }

    private fun export(skin: SkinEntry) {
        val save = {
            exporting = skin.id
            creator.launch(fileName(skin.name))
        }
        if (library.design(skin.id)?.photo == null) return save()
        MaterialAlertDialogBuilder(this)
            .setMessage(R.string.skins_export_photo)
            .setPositiveButton(R.string.confirm) { _, _ -> save() }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun fileName(skin: String): String {
        val time = SimpleDateFormat("yyyyMMdd-HHmm", Locale.ROOT).format(Date())
        return "msime-${skin.replace(UNSAFE_IN_A_FILE_NAME, "_")}-$time.json"
    }

    internal fun writeExport(uri: Uri, id: String) {
        dataExecutor.execute {
            val written = try {
                library.export(id)?.let { text ->
                    contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray()) }
                } != null
            } catch (error: IOException) {
                false
            } catch (error: SecurityException) {
                false
            }
            val message = if (written) R.string.skins_exported else R.string.skins_export_failed
            runOnUiThread { Toast.makeText(this, message, Toast.LENGTH_SHORT).show() }
        }
    }

    private fun receive(uri: Uri) {
        dataExecutor.execute {
            val text = try {
                contentResolver.openInputStream(uri)?.use(::textWithinLimit)
            } catch (error: IOException) {
                null
            } catch (error: SecurityException) {
                null
            }
            runOnUiThread { if (!isFinishing && !isDestroyed) importText(text) }
        }
    }

    private fun textWithinLimit(input: InputStream): String? {
        val reader = input.reader()
        val text = StringBuilder()
        val chunk = CharArray(DEFAULT_BUFFER_SIZE)
        while (text.length <= MAX_IMPORT_CHARS) {
            val read = reader.read(chunk)
            if (read < 0) return text.toString()
            text.append(chunk, 0, read)
        }
        return null
    }

    internal fun importText(text: String?) {
        val suffix = getString(R.string.skins_copy_suffix)
        val skins = library
        dataExecutor.execute {
            var saved = true
            val outcome = try {
                text?.let { skins.importAll(it, suffix) }
            } catch (error: IOException) {
                saved = false
                null
            }
            val full = outcome != null && outcome.failed > 0 && skins.list().size >= MAX_SKINS
            runOnUiThread { if (!isFinishing && !isDestroyed) report(saved, outcome, full) }
        }
    }

    private fun report(saved: Boolean, outcome: ImportOutcome?, full: Boolean) {
        if (!saved) {
            tell(getString(R.string.skins_not_saved))
        } else if (outcome == null) {
            tell(getString(R.string.skins_unreadable_file))
        } else {
            val counts = getString(R.string.skins_imported, outcome.added, outcome.skipped, outcome.failed)
            tell(if (full) counts + "\n" + getString(R.string.skins_full) else counts)
        }
        show()
    }

    private fun tell(message: String) {
        MaterialAlertDialogBuilder(this)
            .setMessage(message)
            .setPositiveButton(R.string.close, null)
            .show()
    }
}

private const val SKIN_TO_EXPORT = "skin_to_export"
