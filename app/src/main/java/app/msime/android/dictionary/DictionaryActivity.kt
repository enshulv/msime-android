/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.dictionary

import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.Menu
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.ArrayAdapter
import android.widget.CheckedTextView
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.graphics.ColorUtils
import app.msime.android.R
import app.msime.android.core.AssetInstaller
import app.msime.android.core.MsimeEngine
import app.msime.android.data.BundledDictionaries
import app.msime.android.data.COMMON_PHRASE_CODE
import app.msime.android.data.DictionaryEntry
import app.msime.android.data.DictionaryRepository
import app.msime.android.data.EntryError
import app.msime.android.data.EntryList
import app.msime.android.data.ImportFileSource
import app.msime.android.data.ImportText
import app.msime.android.data.QuickPhraseLoader
import app.msime.android.data.SeedRepository
import app.msime.android.data.WordKind
import app.msime.android.data.dictionaryImport
import app.msime.android.data.readImportText
import app.msime.android.data.seedImport
import app.msime.android.data.textSeedFile
import app.msime.android.home.DictionaryMessages
import app.msime.android.home.SeedImportDialog
import app.msime.android.home.SeedPage
import app.msime.android.home.exportFileName
import app.msime.android.home.phrasePreview
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.pageToast
import app.msime.android.settings.read
import app.msime.android.settings.ui.TraditionalDisplay
import app.msime.android.theme.Design
import app.msime.android.theme.ThemeManager
import app.msime.android.theme.Ui
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.tabs.TabLayout
import java.io.IOException

private const val BYTE_ORDER_MARK = "\uFEFF"

private const val ENGLISH_WORD_KEY = "="

private const val PICKING = "picking"

private enum class Picking { WORDS, ANNOTATED_WORDS, SEEDS }

class DictionaryActivity : AppCompatActivity() {
    internal lateinit var engine: MsimeEngine
        private set
    private lateinit var repository: DictionaryRepository
    private lateinit var messages: DictionaryMessages
    private lateinit var display: TraditionalDisplay
    private lateinit var toolbar: MaterialToolbar
    private lateinit var search: EditText
    private var titlePrepared = false
    private lateinit var count: TextView
    private lateinit var listView: ListView
    private lateinit var adapter: ArrayAdapter<DictionaryEntry>
    private lateinit var entries: EntryList
    private var kind = WordKind.PINYIN
    private var wubiVersion = 0
    private var selecting = false
    private var closeAfterImport = false
    private var progress: AlertDialog? = null
    private var seeding = false
    private lateinit var words: LinearLayout
    private lateinit var seeds: SeedPage
    private lateinit var seedRepository: SeedRepository
    private lateinit var seedProgress: SeedImportDialog
    private var exported = ""

    private val openFiles = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@registerForActivityResult
        if (picking == Picking.SEEDS) {
            importSeeds(uris)
        } else {
            startImport(uris.map(::source), picking == Picking.ANNOTATED_WORDS)
        }
    }
    private var picking = Picking.WORDS

    private val createFile = registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) write(uri, exported)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        picking = savedInstanceState?.getString(PICKING)?.let(Picking::valueOf) ?: Picking.WORDS
        openEngine()
        repository = DictionaryRepository(engine)
        messages = DictionaryMessages(this)
        display = TraditionalDisplay(this)
        ThemeManager.applyToActivity(this)
        setContentView(R.layout.activity_dictionary)
        toolbar = findViewById(R.id.toolbar)
        val colors = Design.colors(this)
        findViewById<View>(android.R.id.content).setBackgroundColor(colors.bg)
        (findViewById<View>(R.id.dictionary_content).parent as View).setBackgroundColor(colors.bg)
        toolbar.setBackgroundColor(colors.bg)
        toolbar.elevation = 0f
        window.statusBarColor = colors.bg
        window.navigationBarColor = colors.bg
        toolbar.setNavigationIcon(app.msime.android.R.drawable.ic_design_arrow_back)
        toolbar.setNavigationOnClickListener { navigateUp() }
        buildSeeds()
        buildPage(findViewById(R.id.dictionary_content))
        show(WordKind.PINYIN)
        display.apply(findViewById(android.R.id.content))
        if (savedInstanceState == null && intent.getBooleanExtra(EXTRA_ADD_PHRASE, false)) addCommonPhrase()
    }

    private fun addCommonPhrase() {
        val bar = findViewById<TabLayout>(R.id.dictionary_tabs)
        bar.selectTab(bar.getTabAt(tabs().indexOfFirst { it.first == WordKind.PHRASE }))
        edit(null, COMMON_PHRASE_CODE).setOnDismissListener { finishAndRemoveTask() }
    }

    private fun openEngine() {
        val settings = SettingsStore(this)
        engine = MsimeEngine()
        BundledDictionaries.open(engine, this)
        engine.importUserDictionary(AssetInstaller.userDictFile(this).absolutePath)
        QuickPhraseLoader(
            { settings.getString(SettingsStore.K_QUICK_PHRASES, "") },
            engine::importQuickPhrases,
            { settings.setString(SettingsStore.K_QUICK_PHRASES, null) }
        ).load()
        val chosen = settings.read(SettingKeys.InputWubiSchema)
        wubiVersion = BundledDictionaries.wubiVersion(chosen)
        BundledDictionaries.loadWubi(engine, this, wubiVersion)
    }

    private fun styleTabs(bar: TabLayout) {
        val colors = Design.colors(this)
        bar.setSelectedTabIndicator(null)
        bar.setTabTextColors(colors.onSecondaryContainer, colors.onPrimary)
        bar.setBackgroundColor(Color.TRANSPARENT)
        bar.setPadding(0, Ui.dp(this, 6f), 0, Ui.dp(this, 6f))
        bar.clipToPadding = false
        val row = bar.getChildAt(0) as? ViewGroup ?: return
        for (index in 0 until row.childCount) {
            val tab = row.getChildAt(index)
            tab.minimumHeight = Ui.dp(this, 48f)
            tab.minimumWidth = Ui.dp(this, 44f)
            val params = tab.layoutParams as? ViewGroup.MarginLayoutParams
            if (params != null) {
                params.setMargins(Ui.dp(this, 2f), 0, Ui.dp(this, 2f), 0)
                tab.layoutParams = params
            }
            textViews(tab).forEach { view ->
                view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                view.typeface = Ui.medium(this)
            }
        }
    }

    private fun refreshTabs(bar: TabLayout) {
        val colors = Design.colors(this)
        val row = bar.getChildAt(0) as? ViewGroup ?: return
        for (index in 0 until row.childCount) {
            val selected = index == bar.selectedTabPosition
            val pill = Design.rounded(
                this,
                if (selected) colors.primary else colors.secondaryContainer,
                17f
            )
            val inset = Ui.dp(this, 7f)
            val tab = row.getChildAt(index)
            tab.background = android.graphics.drawable.InsetDrawable(pill, 0, inset, 0, inset)
            tab.setPadding(Ui.dp(this, 14f), 0, Ui.dp(this, 14f), 0)
        }
    }

    private fun textViews(view: View): Sequence<TextView> = sequence {
        if (view is TextView) yield(view)
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) yieldAll(textViews(view.getChildAt(index)))
        }
    }

    private fun paintBarTitle(scrolled: Boolean) {
        val toolbar = findViewById<MaterialToolbar>(R.id.toolbar)
        val title = textViews(toolbar).firstOrNull { it.text == toolbar.title } ?: return
        val colors = Design.colors(this)
        if (!titlePrepared) {
            titlePrepared = true
            title.alpha = 0f
            title.translationY = Ui.dp(this, 8f).toFloat()
        }
        title.alpha = if (scrolled) 1f else 0f
        title.translationY = if (scrolled) 0f else Ui.dp(this, 8f).toFloat()
        toolbar.setBackgroundColor(if (scrolled) colors.surfaceContainerHigh else colors.bg)
    }

    private fun tabs(): List<Pair<WordKind, String>> = listOf(
        WordKind.PINYIN to getString(R.string.dictionary_tab_pinyin),
        WordKind.entries[WordKind.WUBI86.ordinal + wubiVersion] to
            getString(R.string.dictionary_tab_wubi, wubiName()),
        WordKind.ENGLISH to getString(R.string.dictionary_tab_english),
        WordKind.LATIN to getString(R.string.dictionary_tab_letters),
        WordKind.JAPANESE to getString(R.string.dictionary_tab_japanese),
        WordKind.PHRASE to getString(R.string.dictionary_tab_phrases)
    )

    private fun wubiName() = when (wubiVersion) {
        0 -> "86"
        1 -> "98"
        else -> getString(R.string.dictionary_wubi_new_century)
    }

    private fun buildPage(container: LinearLayout) {
        val unimported = engine.unimportedUserLines()
        if (unimported > 0) {
            val notice = findViewById<TextView>(R.id.dictionary_notice)
            notice.visibility = View.VISIBLE
            notice.typeface = Ui.regular(this)
            notice.text = display.text(getString(R.string.dictionary_unimported_lines, unimported))
        }
        val colors = Design.colors(this)
        container.addView(Ui.bigTitle(this, getString(R.string.design_page_dict)), 0)
        val shown = tabs()
        val bar = findViewById<TabLayout>(R.id.dictionary_tabs)
        shown.forEach { bar.addTab(bar.newTab().setText(display.text(it.second))) }
        bar.addTab(bar.newTab().setText(display.text(getString(R.string.dictionary_tab_seeds))))
        styleTabs(bar)
        bar.post {
            styleTabs(bar)
            refreshTabs(bar)
        }
        bar.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) {
                refreshTabs(bar)
                val chosen = shown.getOrNull(tab.position)?.first
                if (chosen == null) showSeeds() else show(chosen)
                paintBarTitle(false)
            }

            override fun onTabUnselected(tab: TabLayout.Tab) {
                refreshTabs(bar)
            }

            override fun onTabReselected(tab: TabLayout.Tab) = Unit
        })
        refreshTabs(bar)
        words = LinearLayout(this)
        words.orientation = LinearLayout.VERTICAL
        container.addView(words, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        container.addView(seeds.view, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        seeds.view.visibility = View.GONE
        val searchCard = LinearLayout(this)
        searchCard.orientation = LinearLayout.HORIZONTAL
        searchCard.gravity = Gravity.CENTER_VERTICAL
        searchCard.background = Design.rounded(this, colors.card, Design.GROUP_RADIUS_DP)
        searchCard.setPadding(Ui.dp(this, 18f), 0, Ui.dp(this, 18f), 0)
        val searchIcon = ImageView(this)
        searchIcon.setImageResource(R.drawable.ic_design_search)
        searchIcon.setColorFilter(colors.onSurfaceVariant)
        val searchIconSize = Ui.dp(this, 21f)
        val searchIconParams = LinearLayout.LayoutParams(searchIconSize, searchIconSize)
        searchIconParams.marginEnd = Ui.dp(this, 12f)
        searchCard.addView(searchIcon, searchIconParams)
        search = EditText(this)
        search.hint = getString(R.string.dictionary_search_hint)
        search.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        search.background = null
        search.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        search.typeface = Ui.regular(this)
        search.setTextColor(colors.onSurface)
        search.setHintTextColor(colors.onSurfaceVariant)
        search.setPadding(0, 0, 0, 0)
        search.includeFontPadding = false
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(text: CharSequence, start: Int, count: Int, after: Int) = Unit

            override fun onTextChanged(text: CharSequence, start: Int, before: Int, after: Int) = Unit

            override fun afterTextChanged(text: Editable) = runSearch()
        })
        searchCard.addView(search, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        val searchParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            Ui.dp(this, 54f)
        )
        searchParams.bottomMargin = Ui.dp(this, 8f)
        words.addView(searchCard, searchParams)
        count = TextView(this)
        count.typeface = Ui.regular(this)
        count.setTextSize(TypedValue.COMPLEX_UNIT_SP, Design.SUPPORTING_SP)
        count.setTextColor(colors.onSurfaceVariant)
        count.setPadding(Ui.dp(this, 6f), Ui.dp(this, 6f), Ui.dp(this, 6f), Ui.dp(this, 6f))
        words.addView(count)

        val frame = FrameLayout(this)
        listView = ListView(this)
        listView.divider = ColorDrawable(colors.bg)
        listView.dividerHeight = Ui.dp(this, Design.ROW_GAP_DP)
        listView.background = Design.rounded(this, colors.card, Design.GROUP_RADIUS_DP)
        listView.clipToOutline = true
        adapter = rows()
        listView.adapter = adapter
        listView.setOnItemClickListener { _, _, position, _ -> tapped(entries.entries[position]) }
        listView.setOnItemLongClickListener { _, _, position, _ ->
            selecting = true
            entries.toggle(entries.entries[position])
            render()
            true
        }
        listView.setOnScrollListener(object : AbsListView.OnScrollListener {
            override fun onScrollStateChanged(view: AbsListView, state: Int) = Unit

            override fun onScroll(view: AbsListView, first: Int, visible: Int, total: Int) {
                if (total > 0 && first + visible >= total && entries.loadMore()) render()
                val scrolled = first > 0 || (view.childCount > 0 && view.getChildAt(0).top < 0)
                paintBarTitle(scrolled)
            }
        })
        frame.addView(
            listView,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        val add = LinearLayout(this)
        add.orientation = LinearLayout.HORIZONTAL
        add.gravity = Gravity.CENTER_VERTICAL
        add.setPadding(Ui.dp(this, 17f), 0, Ui.dp(this, 20f), 0)
        val fabShape = Design.rounded(this, colors.primaryContainer, 18f)
        add.background = Design.ripple(
            this,
            ColorUtils.setAlphaComponent(colors.onPrimaryContainer, 0x1C),
            18f,
            fabShape
        )
        add.elevation = Ui.dp(this, 6f).toFloat()
        val addIcon = ImageView(this)
        addIcon.setImageResource(R.drawable.ic_design_add)
        addIcon.setColorFilter(colors.onPrimaryContainer)
        val addIconSize = Ui.dp(this, 24f)
        add.addView(addIcon, LinearLayout.LayoutParams(addIconSize, addIconSize))
        val addLabel = TextView(this)
        addLabel.text = getString(R.string.dictionary_add)
        addLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
        addLabel.typeface = Ui.medium(this)
        addLabel.setTextColor(colors.onPrimaryContainer)
        addLabel.includeFontPadding = false
        val addLabelParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        addLabelParams.marginStart = Ui.dp(this, 10f)
        add.addView(addLabel, addLabelParams)
        add.contentDescription = addLabel.text
        add.setOnClickListener { edit(null) }
        val corner = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Ui.dp(this, Design.FAB_HEIGHT_DP),
            Gravity.BOTTOM or Gravity.END
        )
        corner.setMargins(0, 0, Ui.dp(this, 4f), Ui.dp(this, 18f))
        frame.addView(add, corner)
        words.addView(frame, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        paintBarTitle(false)
    }

    private fun rows() = object : ArrayAdapter<DictionaryEntry>(this, android.R.layout.simple_list_item_1) {
        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val row = convertView as CheckedTextView? ?: CheckedTextView(context).also {
                it.minHeight = Ui.dp(context, Design.ROW_MIN_HEIGHT_DP)
                it.gravity = Gravity.CENTER_VERTICAL
                it.setPadding(
                    Ui.dp(context, Design.ROW_INSET_DP),
                    Ui.dp(context, Design.ROW_VERTICAL_DP),
                    Ui.dp(context, Design.ROW_INSET_DP),
                    Ui.dp(context, Design.ROW_VERTICAL_DP)
                )
                it.setTextSize(TypedValue.COMPLEX_UNIT_SP, Design.ROW_TITLE_SP)
                it.setTextColor(Design.colors(context).onSurface)
            }
            val entry = getItem(position)!!
            val mark = if (entry.kind == WordKind.ZHUYIN) {
                "  " + context.getString(R.string.dictionary_zhuyin_mark)
            } else {
                ""
            }
            val body = if (entry.kind == WordKind.PHRASE) phrasePreview(entry.text) else entry.text
            val typed = if (entry.key.startsWith(ENGLISH_WORD_KEY)) "" else "   [${entry.key}]"
            row.text = display.text("$body$typed   ×${entry.weight}$mark")
            row.isChecked = entry in entries.selected
            if (selecting) {
                row.setCheckMarkDrawable(android.R.drawable.btn_radio)
            } else {
                row.checkMarkDrawable = null
            }
            return row
        }
    }

    private fun buildSeeds() {
        seedRepository = SeedRepository(engine)
        seeds = SeedPage(this, seedRepository, display::text, { pick(Picking.SEEDS) }) {
            if (seeding) rebuildMenu(toolbar.menu)
        }
        seedProgress = SeedImportDialog(this, seedImport, display::text) { seeds.refresh() }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(PICKING, picking.name)
    }

    private fun navigateUp() {
        when {
            seeding -> if (!seeds.back()) finish()
            selecting -> leaveSelection()
            else -> finish()
        }
    }

    private fun showSeeds() {
        seeding = true
        selecting = false
        entries.clearSelection()
        words.visibility = View.GONE
        seeds.view.visibility = View.VISIBLE
        toolbar.title = getString(R.string.design_page_dict)
        seeds.refresh()
    }

    private fun importSeeds(uris: List<Uri>) {
        val files = uris.map { uri ->
            val source = source(uri)
            textSeedFile(source.name, source.read)
        }
        if (!seeds.startImport(files)) return toast(getString(R.string.dictionary_import_busy))
        seedProgress.start()
    }

    private fun show(chosen: WordKind) {
        seeding = false
        words.visibility = View.VISIBLE
        seeds.view.visibility = View.GONE
        seeds.leave()
        kind = chosen
        selecting = false
        entries = EntryList(repository.entries(chosen))
        if (search.text.isEmpty()) runSearch() else search.text.clear()
    }

    private fun runSearch() {
        entries.search(search.text.toString().trim())
        render()
    }

    private fun render() {
        adapter.setNotifyOnChange(false)
        adapter.clear()
        adapter.addAll(entries.entries)
        adapter.notifyDataSetChanged()
        listView.visibility = if (adapter.isEmpty) View.GONE else View.VISIBLE
        val rejection = entries.rejection
        count.text = display.text(
            when {
                rejection != null -> messages.error(rejection, kind)
                entries.total > 0 -> getString(R.string.dictionary_total, entries.total)
                search.text.isNotEmpty() -> getString(R.string.dictionary_no_match)
                else -> getString(R.string.dictionary_no_words)
            }
        )
        toolbar.title = if (selecting) {
            getString(R.string.dictionary_selected, entries.selected.size)
        } else {
            getString(R.string.design_page_dict)
        }
        rebuildMenu(toolbar.menu)
    }

    private fun rebuildMenu(menu: Menu) {
        menu.clear()
        if (seeding) return seeds.buildMenu(menu)
        if (selecting) {
            item(menu, R.string.dictionary_select_all) {
                entries.selectAll()
                render()
            }
            item(menu, R.string.dictionary_delete) { confirmRemoval() }
            return
        }
        item(menu, R.string.dictionary_import_files) { pickFiles(false) }
        if (kind == WordKind.PINYIN || kind in WordKind.WUBI86..WordKind.WUBI_NEW_CENTURY) {
            item(menu, R.string.dictionary_import_words) { pickFiles(true) }
        }
        item(menu, R.string.dictionary_export_file) { exportFile() }
        item(menu, R.string.dictionary_import_clipboard) { importClipboard() }
        item(menu, R.string.dictionary_export_clipboard) { exportClipboard() }
    }

    private fun item(menu: Menu, title: Int, action: () -> Unit) {
        menu.add(Menu.NONE, title, Menu.NONE, title).setOnMenuItemClickListener {
            action()
            true
        }
    }

    private fun tapped(entry: DictionaryEntry) {
        if (selecting) {
            entries.toggle(entry)
            render()
        } else {
            edit(entry)
        }
    }

    private fun leaveSelection() {
        selecting = false
        entries.clearSelection()
        render()
    }

    private fun confirmRemoval() {
        if (entries.selected.isEmpty()) return
        confirm(getString(R.string.dictionary_delete_many, entries.selected.size)) {
            val removal = entries.removeSelected()
            selecting = false
            render()
            toast(messages.removal(removal, kind))
        }
    }

    private fun confirm(question: String, accepted: () -> Unit) {
        MaterialAlertDialogBuilder(this)
            .setMessage(display.text(question))
            .setPositiveButton(R.string.confirm) { _, _ -> accepted() }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun edit(entry: DictionaryEntry?, code: String = ""): AlertDialog {
        val column = LinearLayout(this)
        column.orientation = LinearLayout.VERTICAL
        column.setPadding(Ui.dp(this, 24f), 0, Ui.dp(this, 24f), 0)
        fun field(hint: Int, value: String, numeric: Boolean = false): EditText {
            val input = EditText(this)
            input.hint = getString(hint)
            input.inputType = if (numeric) InputType.TYPE_CLASS_NUMBER else InputType.TYPE_CLASS_TEXT
            input.setText(value)
            column.addView(input)
            return input
        }
        val english = kind == WordKind.ENGLISH
        val word = field(
            if (english) R.string.dictionary_field_shown else R.string.dictionary_field_word,
            entry?.text.orEmpty()
        )
        val readingHint = when (kind) {
            WordKind.PINYIN -> R.string.dictionary_field_reading
            WordKind.ENGLISH -> R.string.dictionary_field_english
            WordKind.LATIN -> R.string.dictionary_field_letter_reading
            WordKind.PHRASE -> R.string.dictionary_field_code
            WordKind.JAPANESE -> R.string.dictionary_field_japanese_reading
            else -> R.string.dictionary_field_code
        }
        val reading = field(readingHint, entry?.key ?: code)
        if (kind == WordKind.PHRASE) {
            word.hint = getString(R.string.dictionary_field_phrase)
            word.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            word.minLines = 3
            word.setText(entry?.text.orEmpty())
        }
        val weight = field(R.string.dictionary_field_weight, entry?.weight?.toString().orEmpty(), numeric = true)
        if (kind == WordKind.PHRASE) {
            weight.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED
        }
        val editable = entry?.kind != WordKind.ZHUYIN
        listOf(word, reading, weight).forEach { it.isEnabled = editable }
        val builder = MaterialAlertDialogBuilder(this)
            .setTitle(if (entry == null) R.string.dictionary_add else R.string.dictionary_edit)
            .setView(column)
            .setNegativeButton(R.string.cancel, null)
        if (editable) builder.setPositiveButton(R.string.dictionary_save, null)
        if (entry != null) {
            builder.setNeutralButton(R.string.dictionary_delete) { _, _ -> confirmDelete(entry) }
        }
        val dialog = builder.show()
        display.apply(column)
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setOnClickListener {
            val typed = weight.text.toString()
            if (typed.isNotEmpty() && typed.toLongOrNull() == null) {
                toast(messages.error(EntryError.WEIGHT_TOO_LARGE, kind))
                return@setOnClickListener
            }
            val result = repository.save(
                kind,
                entry,
                word.text.toString().let { if (kind == WordKind.PHRASE) it else it.trim() },
                reading.text.toString().trim(),
                typed.toLongOrNull()
            )
            if (result.error == EntryError.NONE) {
                dialog.dismiss()
                entries.refresh()
                render()
            } else {
                toast(messages.error(result.error, kind, result.characters, result.syllables))
            }
        }
        return dialog
    }

    private fun confirmDelete(entry: DictionaryEntry) {
        confirm(getString(R.string.dictionary_delete_one, entry.text)) {
            val error = repository.entries(kind).remove(entry)
            entries.refresh()
            render()
            if (error != null) toast(messages.error(error, kind))
        }
    }

    private fun pickFiles(annotate: Boolean) = pick(if (annotate) Picking.ANNOTATED_WORDS else Picking.WORDS)

    private fun pick(purpose: Picking) {
        picking = purpose
        openFiles.launch(arrayOf("*/*"))
    }

    private fun source(uri: Uri): ImportFileSource {
        val resolver = applicationContext.contentResolver
        val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        } ?: uri.lastPathSegment.orEmpty()
        return ImportFileSource(name) {
            checkNotNull(resolver.openInputStream(uri)).use { readImportText(it) }
        }
    }

    private fun startImport(sources: List<ImportFileSource>, annotate: Boolean) {
        val target = kind
        val importer = repository
        val started = dictionaryImport.start(
            sources,
            { if (closeAfterImport) engine.close() },
            { importer.import(target, it, annotate) }
        )
        if (!started) toast(getString(R.string.dictionary_import_busy))
    }

    private fun importChanged() {
        val batch = dictionaryImport
        if (batch.running) {
            val dialog = progress ?: MaterialAlertDialogBuilder(this).setCancelable(false).setMessage("").show()
            dialog.setMessage(display.text(getString(R.string.dictionary_importing, batch.done, batch.files)))
            progress = dialog
            return
        }
        progress?.dismiss()
        progress = null
        val report = batch.report ?: return
        batch.dismiss()
        entries.refresh()
        render()
        val text = messages.report(report, kind)
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dictionary_import_result)
            .setMessage(display.text(text))
            .setPositiveButton(R.string.close, null)
            .setNeutralButton(R.string.dictionary_copy) { _, _ -> copy(text) }
            .show()
    }

    private fun exportFile() {
        exported = repository.export(kind)
        if (exported.isEmpty()) {
            toast(getString(R.string.dictionary_nothing_to_export))
        } else {
            createFile.launch(exportFileName(resources, kind))
        }
    }

    private fun write(uri: Uri, content: String) {
        try {
            checkNotNull(contentResolver.openOutputStream(uri, "wt")).use {
                it.write((BYTE_ORDER_MARK + content).toByteArray(Charsets.UTF_8))
            }
            toast(getString(R.string.dictionary_exported))
        } catch (e: IOException) {
            toast(getString(R.string.dictionary_error_write))
        }
    }

    private fun clipboard() = getSystemService(ClipboardManager::class.java)

    private fun copy(text: String) = clipboard().setPrimaryClip(ClipData.newPlainText("msime-dictionary", text))

    private fun exportClipboard() {
        val content = repository.export(kind)
        if (content.isEmpty()) {
            toast(getString(R.string.dictionary_nothing_to_export))
            return
        }
        copy(content)
        toast(getString(R.string.dictionary_exported))
    }

    private fun importClipboard() {
        val text = clipboard().primaryClip?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
        if (text.isEmpty()) {
            toast(getString(R.string.dictionary_clipboard_empty))
            return
        }
        val name = getString(R.string.dictionary_clipboard_name)
        startImport(listOf(ImportFileSource(name) { ImportText.Read(text) }), false)
    }

    override fun onStart() {
        super.onStart()
        dictionaryImport.observe(::importChanged)
        seedProgress.start()
    }

    override fun onStop() {
        dictionaryImport.observe(null)
        seedProgress.stop()
        seeds.leave()
        progress?.dismiss()
        progress = null
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        if (seeding) return seeds.refresh()
        entries.refresh()
        render()
    }

    override fun onDestroy() {
        engine.saveUserDictionary()
        if (dictionaryImport.running) closeAfterImport = true else engine.close()
        super.onDestroy()
    }

    private fun toast(text: String) {
        pageToast(text, Toast.LENGTH_LONG)
    }

    companion object {
        const val EXTRA_ADD_PHRASE = "add_phrase"
    }
}
