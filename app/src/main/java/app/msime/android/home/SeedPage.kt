/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.home

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.Menu
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.SwitchCompat
import app.msime.android.R
import app.msime.android.data.DictionaryEntry
import app.msime.android.data.EntryError
import app.msime.android.data.EntryList
import app.msime.android.data.SeedFile
import app.msime.android.data.SeedRepository
import app.msime.android.data.SeedSource
import app.msime.android.data.WordKind
import app.msime.android.data.seedImport
import app.msime.android.data.sourceName
import app.msime.android.theme.Ui
import com.google.android.material.dialog.MaterialAlertDialogBuilder

private const val READ_POLL_MILLIS = 100L
private const val UNREAD = "…"

class SeedPage(
    private val context: Context,
    private val repository: SeedRepository,
    private val shown: (String) -> String,
    private val pickFiles: () -> Unit,
    private val changed: () -> Unit
) {
    private var sources: List<SeedSource> = emptyList()
    private var opened: SeedSource? = null
    private var entries: EntryList? = null
    private val note = TextView(context)
    private val top = Ui.button(context, context.getString(R.string.seed_import), true)
    private val list = ListView(context)
    private val adapter = Rows()
    private val handler = Handler(Looper.getMainLooper())
    private val awaitRead = Runnable { refresh() }

    val view = LinearLayout(context).also {
        it.orientation = LinearLayout.VERTICAL
        it.addView(top)
        it.addView(note)
        it.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
    }

    init {
        note.typeface = Ui.regular(context)
        list.adapter = adapter
        list.setOnScrollListener(object : AbsListView.OnScrollListener {
            override fun onScrollStateChanged(view: AbsListView, state: Int) = Unit

            override fun onScroll(view: AbsListView, first: Int, visible: Int, total: Int) {
                if (total > 0 && first + visible >= total && entries?.loadMore() == true) adapter.notifyDataSetChanged()
            }
        })
    }

    fun refresh() {
        handler.removeCallbacks(awaitRead)
        sources = repository.sources()
        if (sources.any { !it.read }) handler.postDelayed(awaitRead, READ_POLL_MILLIS)
        val previous = opened
        val current = sources.firstOrNull { it.id == previous?.id }
        opened = current
        if (current == null || !current.read) {
            entries = null
        } else if (current.on == previous?.on && entries != null) {
            entries?.refresh()
        } else {
            entries = EntryList(repository.entries(current)).also { it.search("") }
        }
        render()
        changed()
    }

    fun leave() {
        handler.removeCallbacks(awaitRead)
        repository.releaseSwitchedOff()
    }

    fun back(): Boolean {
        if (opened == null) return false
        opened = null
        refresh()
        return true
    }

    fun startImport(files: List<SeedFile>): Boolean = seedImport.start(files, repository::beginImport)

    fun buildMenu(menu: Menu) {
        val source = opened
        if (source == null) {
            item(menu, R.string.seed_import, pickFiles)
            return
        }
        item(menu, R.string.seed_rename) { rename(source) }
        item(menu, R.string.seed_delete) { confirmDelete(source) }
    }

    private fun item(menu: Menu, title: Int, action: () -> Unit) {
        menu.add(Menu.NONE, title, Menu.NONE, title).setOnMenuItemClickListener {
            action()
            true
        }
    }

    private fun render() {
        val source = opened
        top.text = shown(
            context.getString(if (source == null) R.string.seed_import else R.string.seed_back)
        )
        top.setOnClickListener { if (opened == null) pickFiles() else back() }
        note.text = shown(
            when {
                source != null ->
                    source.name + "  " +
                        (entries?.let { context.getString(R.string.seed_count, it.total) } ?: UNREAD)

                sources.isEmpty() -> context.getString(R.string.seed_none)

                else -> ""
            }
        )
        adapter.notifyDataSetChanged()
    }

    private inner class Rows : BaseAdapter() {
        override fun getCount() = if (opened == null) sources.size else entries?.entries?.size ?: 0

        override fun getItem(position: Int): Any =
            if (opened == null) sources[position] else checkNotNull(entries).entries[position]

        override fun getItemId(position: Int) = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View =
            if (opened == null) sourceRow(sources[position]) else entryRow(checkNotNull(entries).entries[position])
    }

    private fun label(text: String) = TextView(context).also {
        it.minHeight = Ui.dp(context, 48f)
        it.gravity = Gravity.CENTER_VERTICAL
        it.setPadding(0, Ui.dp(context, 8f), 0, Ui.dp(context, 8f))
        it.setTextColor(Ui.attrColor(context, com.google.android.material.R.attr.colorOnSurface, 0xFF191D18.toInt()))
        it.text = shown(text)
    }

    private fun sourceRow(source: SeedSource): View {
        val row = LinearLayout(context)
        row.gravity = Gravity.CENTER_VERTICAL
        val count = if (source.read) context.getString(R.string.seed_count, source.count) else UNREAD
        val name = label(source.name + "\n" + count)
        name.setOnClickListener {
            if (sources.any { !it.read }) return@setOnClickListener
            opened = source
            entries = null
            refresh()
        }
        row.addView(name, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val use = SwitchCompat(context)
        use.isChecked = source.on
        use.isEnabled = source.read
        use.contentDescription = shown(context.getString(R.string.seed_use, source.name))
        use.setOnCheckedChangeListener { _, on ->
            if (!repository.switch(source.id, on)) toast(context.getString(R.string.seed_failed))
            refresh()
        }
        row.addView(use)
        return row
    }

    private fun entryRow(entry: DictionaryEntry): View {
        val row = label("${entry.text}   [${entry.key}]   ×${entry.weight}")
        row.setOnClickListener { edit(entry) }
        row.setOnLongClickListener {
            confirmRemoval(entry)
            true
        }
        return row
    }

    private fun confirm(question: String, accepted: () -> Unit) {
        MaterialAlertDialogBuilder(context)
            .setMessage(shown(question))
            .setPositiveButton(R.string.confirm) { _, _ -> accepted() }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun confirmRemoval(entry: DictionaryEntry) {
        val source = opened ?: return
        confirm(context.getString(R.string.dictionary_delete_one, entry.text)) {
            val error = repository.entries(source).remove(entry)
            if (error != null) toast(DictionaryMessages(context).error(error, entry.kind))
            refresh()
        }
    }

    private fun confirmDelete(source: SeedSource) {
        confirm(context.getString(R.string.seed_delete_question, source.name)) {
            if (!repository.delete(source.id)) toast(context.getString(R.string.seed_failed))
            refresh()
        }
    }

    private fun column(vararg fields: EditText) = LinearLayout(context).also { column ->
        column.orientation = LinearLayout.VERTICAL
        column.setPadding(Ui.dp(context, 24f), 0, Ui.dp(context, 24f), 0)
        fields.forEach(column::addView)
    }

    private fun field(hint: Int, value: String, type: Int = InputType.TYPE_CLASS_TEXT) = EditText(context).also {
        it.hint = context.getString(hint)
        it.inputType = type
        it.setText(value)
    }

    private fun rename(source: SeedSource) {
        val name = field(R.string.seed_name, source.name)
        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.seed_rename)
            .setView(column(name))
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.dictionary_save) { _, _ ->
                val chosen = sourceName(name.text.toString(), "")
                if (chosen.isEmpty()) {
                    toast(context.getString(R.string.seed_name_invalid))
                } else if (!repository.rename(source.id, chosen)) {
                    toast(context.getString(R.string.seed_failed))
                }
                refresh()
            }
            .show()
    }

    private fun edit(entry: DictionaryEntry) {
        val source = opened ?: return
        if (entry.kind != WordKind.PINYIN) return toast(context.getString(R.string.seed_letters_fixed))
        if (entry.readOnly) return toast(context.getString(R.string.seed_off))
        val word = field(R.string.dictionary_field_word, entry.text)
        val reading = field(R.string.dictionary_field_reading, entry.key)
        val weight = field(R.string.dictionary_field_weight, entry.weight.toString(), InputType.TYPE_CLASS_NUMBER)
        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle(R.string.dictionary_edit)
            .setView(column(word, reading, weight))
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.dictionary_save, null)
            .setNeutralButton(R.string.dictionary_delete) { _, _ -> confirmRemoval(entry) }
            .show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val result = repository.save(
                source.id,
                entry,
                word.text.toString().trim(),
                reading.text.toString().trim(),
                weight.text.toString().toLongOrNull()
            )
            if (result.error == EntryError.NONE) {
                dialog.dismiss()
                refresh()
            } else {
                val messages = DictionaryMessages(context)
                toast(messages.error(result.error, entry.kind, result.characters, result.syllables))
            }
        }
    }

    private fun toast(text: String) {
        Toast.makeText(context, shown(text), Toast.LENGTH_LONG).show()
    }
}
