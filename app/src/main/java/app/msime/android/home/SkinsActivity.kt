/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.home

import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import app.msime.android.R
import app.msime.android.community.CommunityActivity
import app.msime.android.data.dataExecutor
import app.msime.android.settings.LocalizedCatalog
import app.msime.android.settings.SettingControl
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.pageToast
import app.msime.android.settings.ui.SettingsPreview
import app.msime.android.skin.BuiltInTheme
import app.msime.android.skin.ImportOutcome
import app.msime.android.skin.Look
import app.msime.android.skin.MAX_IMPORT_CHARS
import app.msime.android.skin.MAX_SKINS
import app.msime.android.skin.SkinChoice
import app.msime.android.skin.SkinDesign
import app.msime.android.skin.SkinEntry
import app.msime.android.skin.SkinLibrary
import app.msime.android.skin.paint.SkinPhotos
import app.msime.android.skin.paint.SkinPreview
import app.msime.android.theme.Design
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
private val UNSAFE_IN_A_FILE_NAME = Regex("[\\p{Cc}\\s/\\\\:*?\"<>|]")

private fun previewOf(context: Context, design: SkinDesign, width: Int, height: Int): Drawable =
    SkinPreview(design, context.resources.displayMetrics.density).apply { prepare(width, height) }

class SkinsActivity : AppCompatActivity() {
    private val library by lazy { SkinLibrary.of(this) }
    private val choice by lazy { SkinChoice.of(this) }
    private lateinit var rows: LinearLayout
    private var dark = false
    private var picks = 0
    private var loadVersion = 0
    private var exporting: String? = null
    private val previews = HashMap<SkinEntry, LazyPreview>()
    private val cards = ArrayList<Pair<View, LazyPreview>>()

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
        rows = pageContent(getString(R.string.design_page_skin), ::showVisible)
        rows.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> showVisible() }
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

    override fun onStop() {
        super.onStop()
        cards.forEach { it.second.release() }
    }

    private fun showVisible() {
        val visible = Rect()
        for ((view, preview) in cards) {
            if (view.getLocalVisibleRect(visible)) preview.want(view.width, view.height) else preview.release()
        }
    }

    private fun show(switching: Boolean = false) {
        val shownDark = dark
        val version = ++loadVersion
        if (rows.childCount == 0 || switching) render(emptyList(), choice.themePicked(shownDark), loading = true)
        dataExecutor.execute {
            val skins = library.list()
            val picked = choice.picked(shownDark)
            runOnUiThread {
                if (!isFinishing && !isDestroyed && version == loadVersion) render(skins, picked)
            }
        }
    }

    private fun render(skins: List<SkinEntry>, picked: Look?, loading: Boolean = false) {
        cards.forEach { it.second.release() }
        cards.clear()
        rows.removeAllViews()
        if (!loading) {
            val preview = layoutInflater.inflate(R.layout.skin_keyboard_preview, rows, false)
            (preview as SettingsPreview).showSkin(dark, picked as? Look.Design)
            preview.setOnClickListener { startActivity(Intent(this, HomeActivity::class.java)) }
            rows.addView(preview)
        }
        rows.addView(modeSwitch())
        rows.addView(Ui.sectionHeader(this, getString(R.string.skins_built_in)))
        option(getString(R.string.skins_follow), picked == null && !loading) { choice.choose(dark, null) }
        rows.addView(presets(picked))
        rows.addView(Ui.sectionHeader(this, getString(R.string.skins_mine)))
        if (skins.isEmpty() && !loading) {
            rows.addView(Ui.row(this, 0, getString(R.string.skins_none), null, null, null))
        }
        for (skin in skins) rows.addView(card(skin, (picked as? Look.Design)?.id == skin.id))
        rows.addView(
            Ui.row(this, 0, getString(R.string.skins_import), getString(R.string.skins_import_summary), null) {
                opener.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
            }
        )
        rows.addView(
            Ui.row(this, 0, getString(R.string.home_community), null, Ui.chevron(this)) {
                startActivity(Intent(this, CommunityActivity::class.java))
            }
        )
    }

    private fun presets(picked: Look?): View {
        val grid = GridLayout(this)
        grid.columnCount = if (resources.configuration.screenWidthDp < 360) 3 else 4
        val names = themeNames()
        val colors = Design.colors(this)
        val gap = Ui.dp(this, 5f)
        for (theme in BuiltInTheme.entries.filter { it.dark == dark }) {
            val look = Look.Theme(theme.id)
            val selected = look == picked
            val tile = TextView(this)
            tile.text = (if (selected) SELECTED else "") + names.getValue(theme.id)
            tile.gravity = Gravity.CENTER
            tile.textSize = 12.5f
            tile.typeface = Ui.medium(this)
            tile.setTextColor(if (selected) colors.primary else colors.onSurface)
            tile.isSelected = selected
            tile.compoundDrawablePadding = Ui.dp(this, 6f)
            val palette = requireNotNull(ThemeManager.builtin(theme.id))
            val edge = if (selected) colors.primary else colors.outlineVariant
            val sample = PresetThumbnail(palette, edge, selected)
            val size = Ui.dp(this, if (grid.columnCount == 3) 68f else 78f)
            sample.setBounds(0, 0, size, (size / 1.22f).toInt())
            tile.setCompoundDrawables(null, sample, null, null)
            tile.setOnClickListener {
                picks++
                choice.choose(dark, look)
                show()
            }
            grid.addView(
                tile,
                GridLayout.LayoutParams().apply {
                    width = 0
                    columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                    setMargins(gap, gap, gap, Ui.dp(this@SkinsActivity, 9f))
                }
            )
        }
        return grid
    }

    private fun themeNames(): Map<Any, String> {
        val setting = LocalizedCatalog.entries(this).first { it.key == SettingKeys.AndroidKeyboardTheme.KEY }
        val choices = setting.control as SettingControl.Choice
        return choices.values.zip(choices.labels).toMap()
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
                if (dark != forDark) {
                    dark = forDark
                    show(switching = true)
                }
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
                picks++
                choose()
                show()
            }
        )
    }

    private fun preview(skin: SkinEntry): LazyPreview {
        val context = applicationContext
        val skins = library
        return previews.getOrPut(skin) {
            LazyPreview { width, height -> skins.design(skin.id)?.let { previewOf(context, it, width, height) } }
        }
    }

    private fun card(skin: SkinEntry, selected: Boolean): View {
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.setPadding(0, Ui.dp(this, GAP_DP), 0, Ui.dp(this, GAP_DP))
        val preview = View(this)
        val picture = preview(skin)
        preview.background = picture
        cards.add(preview to picture)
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
        val chosenFor = dark
        val pick = ++picks
        dataExecutor.execute {
            val design = library.current(id)
            runOnUiThread {
                if (pick != picks) return@runOnUiThread
                val gone = isFinishing || isDestroyed
                if (design != null) choice.choose(chosenFor, Look.Design(id, design))
                if (gone) return@runOnUiThread
                if (design == null) tell(getString(R.string.skins_unreadable_one)) else show()
            }
        }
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
            runOnUiThread { pageToast(message) }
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
            val unshown = outcome?.let { unshown(skins, it) } ?: 0
            runOnUiThread { if (!isFinishing && !isDestroyed) report(saved, outcome, full, unshown) }
        }
    }

    private fun unshown(skins: SkinLibrary, outcome: ImportOutcome): Int = outcome.ids.values.distinct().count { id ->
        skins.design(id)?.photo?.let { !SkinPhotos.shows(it) } == true
    }

    private fun report(saved: Boolean, outcome: ImportOutcome?, full: Boolean, unshown: Int) {
        if (!saved) {
            tell(getString(R.string.skins_not_saved))
        } else if (outcome == null) {
            tell(getString(R.string.skins_unreadable_file))
        } else {
            val counts = getString(R.string.skins_imported, outcome.added, outcome.skipped, outcome.failed)
            val notes = listOfNotNull(
                counts,
                getString(R.string.skins_full).takeIf { full },
                getString(R.string.skins_photo_too_large, unshown).takeIf { unshown > 0 }
            )
            tell(notes.joinToString("\n"))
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
