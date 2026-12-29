/*
 * SPDX-License-Identifier: LGPL-2.1-or-later AND GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 * Settings sections adapted from fcitx5-android ui/main/settings/behavior/ *.
 */
package app.msime.android.settings

import android.content.Intent
import android.os.Bundle
import android.provider.OpenableColumns
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.widget.CompoundButton
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.activity.result.contract.ActivityResultContracts
import app.msime.android.R
import app.msime.android.home.ClipboardSwitch
import app.msime.android.home.KeySoundChooser
import app.msime.android.home.SetupStatus
import app.msime.android.home.VoiceCheckActivity
import app.msime.android.home.VoiceReadiness
import app.msime.android.settings.ui.AboutPage
import app.msime.android.settings.ui.ChordRules
import app.msime.android.settings.ui.ConsentPrompts
import app.msime.android.settings.ui.Dialogs
import app.msime.android.settings.ui.DocumentPage
import app.msime.android.settings.ui.ExternalEntries
import app.msime.android.settings.ui.ExternalEntry
import app.msime.android.settings.ui.PageRow
import app.msime.android.settings.ui.Prerequisites
import app.msime.android.settings.ui.RestylingActivity
import app.msime.android.settings.ui.SearchItem
import app.msime.android.settings.ui.SettingRows
import app.msime.android.settings.ui.SettingSliders
import app.msime.android.settings.ui.SettingsPageModel
import app.msime.android.settings.ui.SettingsPreview
import app.msime.android.settings.ui.SettingsSearch
import app.msime.android.settings.ui.TraditionalDisplay
import app.msime.android.settings.ui.WriteRule
import app.msime.android.theme.FontImport
import app.msime.android.theme.Fonts
import app.msime.android.theme.ThemeManager
import app.msime.android.theme.Ui
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.color.DynamicColors
import java.io.IOException

class SettingsActivity : RestylingActivity() {
    private lateinit var content: LinearLayout
    private lateinit var display: TraditionalDisplay
    private lateinit var dialogs: Dialogs
    private lateinit var external: List<ExternalEntry>
    private var importing: SettingEntry? = null
    private var status: SetupStatus? = null
    private var rows: SettingRows? = null
    private var preview: SettingsPreview? = null
    private var keySounds: KeySoundChooser? = null
    private var searchAgain: (() -> Unit)? = null
    private var voice: VoiceReadiness? = null
    private val prerequisites by lazy { Prerequisites(this) }
    private val prompts by lazy { ConsentPrompts(this, decorate = display::apply) }

    private val fontPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val entry = importing
        if (uri == null || entry == null) return@registerForActivityResult
        val name = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        } ?: uri.lastPathSegment.orEmpty()
        val outcome = try {
            contentResolver.openInputStream(uri)?.use { Fonts.library(this).import(name, it) }
        } catch (e: IOException) {
            null
        }
        when (outcome) {
            is FontImport.Added -> {
                SettingsStore(this).setString(entry.storage, outcome.choice)
                recreate()
            }

            FontImport.TooLarge -> dialogs.message(entry.title, getString(R.string.font_too_large))

            FontImport.Unreadable, null -> dialogs.message(entry.title, getString(R.string.font_unreadable))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        savedInstanceState?.getString(STATE_IMPORTING)?.let { key ->
            importing = SettingCatalog.entries.firstOrNull { it.key == key }
        }
        setContentView(R.layout.activity_settings)
        content = findViewById(R.id.settings_content)
        display = TraditionalDisplay(this)
        dialogs = Dialogs(this, display)
        external = ExternalEntries.load(this)
        val toolbar: MaterialToolbar = findViewById(R.id.toolbar)
        toolbar.setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material)
        toolbar.navigationContentDescription = display.text(getString(R.string.back))
        toolbar.setNavigationOnClickListener { finish() }
        val document = intent.getStringExtra(EXTRA_DOCUMENT)
        val page = SettingPage.values().firstOrNull { it.name == intent.getStringExtra(EXTRA_PAGE) }
        val title = when {
            document != null -> getString(DocumentPage.title(document))
            page != null -> titleOf(page)
            else -> getString(R.string.settings_title)
        }
        toolbar.title = display.text(title)
        when {
            document != null -> DocumentPage.build(this, content, document)
            page != null -> buildPage(page)
            else -> buildCategories()
        }
        display.apply(content)
        if (savedInstanceState == null && intent.getBooleanExtra(EXTRA_VOICE_DOWNLOAD, false)) voice?.offerDownload()
        if (page == SettingPage.APPEARANCE) showPreview()
        if (display.enabled) ScriptDisplay.prepare { if (!isDestroyed) recreate() }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_IMPORTING, importing?.key)
    }

    override fun onResume() {
        super.onResume()
        prompts.refresh()
        status?.refresh()
        rows?.refresh()
        voice?.render()
        preview?.show(emptyMap())
        keySounds?.refresh()
        searchAgain?.invoke()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            status?.refresh()
            voice?.render()
        }
    }

    private fun showPreview() {
        findViewById<View>(R.id.settings_preview).visibility = View.VISIBLE
        preview = keyboardPreview().also {
            it.reserve(SettingSliders.tallestPreview(it::automaticHeightPercent))
            it.show(emptyMap())
        }
    }

    private fun keyboardPreview() = findViewById<View>(R.id.settings_preview) as SettingsPreview

    private fun titleOf(page: SettingPage): String = resources.getStringArray(R.array.setting_pages)[page.ordinal]

    private fun openPage(page: SettingPage, anchor: String? = null) {
        val intent = Intent(this, SettingsActivity::class.java).putExtra(EXTRA_PAGE, page.name)
        if (anchor != null) intent.putExtra(EXTRA_ANCHOR, anchor)
        startActivity(intent)
    }

    private fun card(): LinearLayout {
        val card = Ui.card(this)
        content.addView(card)
        return card.getChildAt(0) as LinearLayout
    }

    private fun buildCategories() {
        val slot = LinearLayout(this)
        slot.orientation = LinearLayout.VERTICAL
        content.addView(slot)
        status = SetupStatus(this, slot, display::apply).also { it.refresh() }
        prompts.addRows(content)
        val field = EditText(this)
        field.id = R.id.settings_search
        field.hint = display.text(getString(R.string.search_settings))
        field.isSingleLine = true
        content.addView(field)
        val list = LinearLayout(this)
        list.orientation = LinearLayout.VERTICAL
        content.addView(list)
        showCategories(list)
        fun fill() {
            list.removeAllViews()
            val typed = field.text.toString()
            val query = if (finds(typed)) typed else withoutComposing(field.text)
            if (query.isBlank()) showCategories(list) else showResults(list, query)
            display.apply(list)
        }
        searchAgain = { if (field.text.isNotBlank()) fill() }
        field.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(text: CharSequence?, start: Int, count: Int, after: Int) = Unit

            override fun onTextChanged(text: CharSequence?, start: Int, before: Int, count: Int) = Unit

            override fun afterTextChanged(text: Editable?) = fill()
        })
    }

    private fun showCategories(list: LinearLayout) {
        val card = Ui.card(this)
        val inner = card.getChildAt(0) as LinearLayout
        for (page in SettingsPageModel.pages(external)) {
            inner.addView(Ui.row(this, 0, titleOf(page), null, Ui.chevron(this)) { openPage(page) })
        }
        list.addView(card)
    }

    private fun matches(query: String): List<SearchItem> {
        val items = SettingsSearch.settings(LocalizedCatalog.entries(this)) + external.map { it.item }
        return SettingsSearch.search(query, items) { pageText(it, display.enabled) }
    }

    private fun finds(query: String): Boolean = query.isNotBlank() && matches(query).isNotEmpty()

    private fun withoutComposing(text: Editable): String {
        val start = BaseInputConnection.getComposingSpanStart(text)
        val end = BaseInputConnection.getComposingSpanEnd(text)
        return if (start in 0 until end) text.removeRange(start, end).toString() else text.toString()
    }

    private fun showResults(list: LinearLayout, query: String) {
        val found = matches(query)
        val card = Ui.card(this)
        val inner = card.getChildAt(0) as LinearLayout
        if (found.isEmpty()) {
            inner.addView(Ui.row(this, 0, getString(R.string.nothing_found), null, null, null))
        }
        for (item in found) {
            inner.addView(resultRow(item))
        }
        list.addView(card)
    }

    private fun resultRow(item: SearchItem): View {
        val state = prerequisites.of(item.anchor)?.takeIf { it.stopped }
        val place = titleOf(item.page)
        val subtitle = state?.let { "$place\n${it.message}" } ?: place
        val row = Ui.row(this, 0, item.title, subtitle, Ui.chevron(this)) { openPage(item.page, item.anchor) }
        if (state != null) {
            row.getChildAt(0).alpha = UNAVAILABLE_ALPHA
            row.contentDescription =
                display.text(getString(R.string.setting_unavailable, "${item.title} $place", state.message))
        }
        return row
    }

    private fun buildPage(page: SettingPage) {
        val anchor = intent.getStringExtra(EXTRA_ANCHOR)
        val collapsing = mutableListOf<() -> Unit>()
        val rows = SettingRows(
            this,
            display,
            rules(),
            ::importFont,
            ::changed,
            replacements = replacements(),
            notes = mapOf(SettingKeys.AndroidThemeSeed.KEY to ::seedReach),
            prompts = prompts,
            prerequisites = prerequisites,
            revealed = anchor,
            refreshed = { collapsing.forEach { it() } },
            preview = { preview?.show(it) },
            automaticHeight = { keyboardPreview().automaticHeightPercent() },
            tryOut = { key, from -> keyboardPreview().tryOut(key, from) }
        )
        this.rows = rows
        if (page == SettingPage.VOICE) voice = voiceReadiness()
        val about = AboutPage(this) { startActivity(documentIntent(it)) }
        val sections = SettingsPageModel.sections(page, external, LocalizedCatalog.entries(this))
        prompts.addRows(content, granted = { voice?.render() })
        var target: View? = null
        fun add(title: String, extra: (LinearLayout) -> Unit = {}) {
            val header = Ui.sectionHeader(this, title)
            content.addView(header)
            val card = card()
            extra(card)
            for (row in sections.firstOrNull { it.title == title }?.rows.orEmpty()) {
                val (view, key) = when (row) {
                    is PageRow.Setting -> rows.add(card, row.entry) to row.entry.key
                    is PageRow.External -> addExternal(card, row.entry) to row.entry.item.anchor
                }
                if (key == SettingKeys.VoiceInputVoiceInput.KEY) voice?.let { card.addView(it.view) }
                if (key == VoiceCheckActivity::class.java.name && key != anchor) {
                    collapsing.add {
                        view.visibility = if (voice?.offersCheck == false) View.GONE else View.VISIBLE
                    }
                }
                if (key == anchor) target = view
                if (key == SettingKeys.AndroidSoundMode.KEY) addKeySounds(card)
            }
            collapsing.add {
                val shown = (0 until card.childCount).any { card.getChildAt(it).visibility == View.VISIBLE }
                header.visibility = if (shown) View.VISIBLE else View.GONE
                (card.parent as View).visibility = header.visibility
            }
        }
        val fixed = if (page == SettingPage.ABOUT) {
            listOf(
                getString(R.string.section_help) to about::helpSection,
                getString(R.string.section_feedback) to about::feedbackSection,
                getString(R.string.section_about) to about::aboutSection
            )
        } else {
            emptyList()
        }
        for ((title, extra) in fixed) add(title, extra)
        for (section in sections) if (fixed.none { it.first == section.title }) add(section.title)
        voice?.let { collapsing.add(0, it::render) }
        collapsing.forEach { it() }
        target?.let(::highlight)
    }

    private fun voiceReadiness(): VoiceReadiness {
        val switch = LocalizedCatalog.entries(this).first { it.key == SettingKeys.VoiceInputVoiceInput.KEY }
        return VoiceReadiness(this, display, prompts, switch.notice)
    }

    private fun addKeySounds(card: LinearLayout) {
        val chooser = KeySoundChooser(this)
        card.addView(chooser.view)
        chooser.refresh()
        keySounds = chooser
    }

    private fun addExternal(card: LinearLayout, entry: ExternalEntry): View {
        val item = entry.item
        val row = Ui.row(this, 0, item.title, item.summary, Ui.chevron(this)) {
            startActivity(Intent().setComponent(entry.component))
        }
        card.addView(row)
        return row
    }

    private fun highlight(view: View) {
        val colour = Ui.attrColor(this, com.google.android.material.R.attr.colorSecondaryContainer)
        val background = view.background
        view.setBackgroundColor(colour)
        view.postDelayed({ view.background = background }, HIGHLIGHT_MILLIS)
        val scroll = content.parent as ScrollView
        view.post {
            val offset = android.graphics.Rect()
            view.getDrawingRect(offset)
            scroll.offsetDescendantRectToMyCoords(view, offset)
            scroll.smoothScrollTo(0, offset.top)
        }
    }

    private fun documentIntent(document: String): Intent =
        Intent(this, SettingsActivity::class.java).putExtra(EXTRA_DOCUMENT, document)

    private fun rules(): Map<String, WriteRule> = ChordRules.rules(this, dialogs) + mapOf(
        SettingKeys.VoiceInputVoiceInput.KEY to WriteRule { value, _, apply ->
            if (value == true) voice?.turnedOn()
            apply()
        },
        SettingKeys.UtilityClipboardHistory.KEY to WriteRule { value, revert, apply ->
            val clipboard = ClipboardSwitch(this)
            val lost = if (value == true) 0 else clipboard.entriesLostByDisabling()
            val accept = {
                clipboard.set(value == true)
                apply()
            }
            if (lost == 0) {
                accept()
            } else {
                dialogs.confirm(
                    getString(R.string.clipboard_off_title),
                    getString(R.string.clipboard_off_message, lost),
                    accept,
                    revert
                )
            }
        },
        SettingKeys.InputShuangpinSchema.KEY to WriteRule { _, _, apply ->
            CustomSchemeChoice(SettingsStore(this)).clearCustomLayout()
            apply()
        },
        SettingKeys.AndroidThemeSeed.KEY to WriteRule { _, _, apply ->
            ThemeManager.setAuto(this, false)
            apply()
        }
    )

    private fun seedReach(): String? =
        getString(R.string.seed_keyboard_only).takeUnless { DynamicColors.isDynamicColorAvailable() }

    private fun replacements(): Map<String, () -> String?> =
        mapOf(SettingKeys.InputShuangpinSchema.KEY to ::customLayoutName)

    private fun customLayoutName(): String? {
        val name = CustomSchemeChoice(SettingsStore(this)).customLayout() ?: return null
        return getString(R.string.custom_layout_in_use, name)
    }

    private fun importFont(entry: SettingEntry) {
        importing = entry
        fontPicker.launch(arrayOf("*/*"))
    }

    private fun changed(entry: SettingEntry) {
        keySounds?.refresh()
        if (entry.key in REDRAWN) recreate() else preview?.show(emptyMap())
    }

    companion object {
        const val EXTRA_PAGE = "page"
        const val EXTRA_ANCHOR = "anchor"
        const val EXTRA_DOCUMENT = "document"
        const val EXTRA_VOICE_DOWNLOAD = "voice_download"
        private const val STATE_IMPORTING = "importing"
        private const val HIGHLIGHT_MILLIS = 1500L
        private const val UNAVAILABLE_ALPHA = 0.38f
        private val REDRAWN = setOf(
            SettingKeys.AndroidThemeAuto.KEY,
            SettingKeys.AndroidThemeSeed.KEY,
            SettingKeys.AppearanceThemeMode.KEY,
            SettingKeys.AppearanceThemeSettings.KEY,
            SettingKeys.AppearanceSettingsTraditional.KEY
        )
    }
}
